package com.migrator.app.service.migration;

import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import com.migrator.app.enums.profile.DuplicateAction;
import com.migrator.app.enums.profile.WriteMode;
import com.migrator.app.service.connection.DynamicDataSourceService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Writes one composed row into the destination (Project_Requirement.md §10, §15).
 *
 * <p>One row at a time rather than a JDBC batch, and that is a deliberate trade. A batched insert
 * is faster and tells you almost nothing when it fails: the driver reports that something in the
 * batch was rejected, and recovering which row means replaying them individually anyway. Since
 * §16 requires every failed record to be stored with its own error, the replay would be the common
 * case rather than the exception. Rows are written inside one transaction per batch, so the cost
 * that actually matters - the commit - is still paid once per batch and not once per row.</p>
 *
 * <p>The key the destination assigned comes back with {@code RETURNING}, which is what feeds the
 * identity map. Without it a generated key would have to be re-read with a second query per row,
 * and there would be no reliable way to know which row it belonged to.</p>
 */
@Component
@RequiredArgsConstructor
public class DestinationWriter {

    /**
     * Type names that may be written straight into a {@code cast(? as ...)}.
     *
     * <p>An allow-list by shape rather than by enumeration: {@code information_schema} reports types
     * as plain SQL names ({@code uuid}, {@code numeric}, {@code timestamp without time zone}), and
     * anything matching that shape is safe to interpolate. It excludes {@code USER-DEFINED} and
     * {@code ARRAY} - the two names that are descriptions rather than types - and, being an
     * allow-list, excludes anything unexpected by default.</p>
     */
    private static final Pattern CASTABLE = Pattern.compile("[a-z][a-z ]{0,40}");

    /** Text columns take a String as it is; casting one to itself would be noise. */
    private static final Set<String> TEXT_TYPES = Set.of(
            "text", "character varying", "varchar", "character", "char", "bpchar", "name", "citext");

    private final DynamicDataSourceService dataSourceService;

    /** What happened to one row. */
    public record Written(boolean inserted, boolean skipped, String destinationKey,
                          String destinationKeyType) {

        /** Named apart from the {@code skipped()} accessor, which a record generates for us. */
        static Written skip() {
            return new Written(false, true, null, null);
        }
    }

    /**
     * A writer bound to one table pairing, so the statement is built once rather than per row.
     *
     * <p>On a hundred thousand rows the difference between formatting a string per row and reusing
     * a prepared one is not academic; it is most of the write time.</p>
     */
    public void assertExecutionWritable(com.migrator.app.entity.migration.MigrationRun run, DbConnection destination) {
        if (run.getRolledBackAt() != null || new DestinationLedger(dataSourceService.jdbcTemplate(destination)).rollbackStarted(run.getExecutionId()))
            throw new com.migrator.app.core.exception.BadRequestException("Rollback has started; this run cannot resume or retry.");
    }

    public Session open(DbConnection destination, TableMappingRes table,
                        List<String> destinationColumns,
                        List<SchemaColumnRes> destinationSchema) {
        return new Session(dataSourceService.jdbcTemplate(destination), schemaOf(destination),
                table, destinationColumns, destinationSchema);
    }

    /** One table pairing's write path. */
    public static final class Session {

        private final JdbcTemplate jdbc;
        private DestinationLedger ledger;
        private String executionId;
        private String sourceKey;
        private final String schema;
        public Session execution(String id) {
            this.executionId = java.util.Objects.requireNonNull(id);
            this.ledger = new DestinationLedger(jdbc);
            ledger.initialize();
            return this;
        }
        private final Map<String, java.sql.PreparedStatement> statements = new java.util.LinkedHashMap<>();
        public <T> T batch(java.util.function.Supplier<T> work) {
            try { return ledger.batch(work); }
            finally {
                for (var statement : statements.values()) try { statement.close(); } catch (java.sql.SQLException ignored) { }
                statements.clear();
            }
        }
        private List<Object> returning(String sql, Object[] arguments) {
            return jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<List<Object>>) connection -> {
                java.sql.PreparedStatement statement = statements.get(sql);
                if (statement == null || statement.isClosed()) {
                    if (statements.size() >= 64) {
                        var first = statements.keySet().iterator().next();
                        statements.remove(first).close();
                    }
                    statement = connection.prepareStatement(sql);
                    statements.put(sql, statement);
                }
                statement.clearParameters();
                for (int i=0; i<arguments.length; i++) org.springframework.jdbc.core.StatementCreatorUtils.setParameterValue(
                    statement, i+1, org.springframework.jdbc.core.SqlTypeValue.TYPE_UNKNOWN, arguments[i]);
                List<Object> keys = new ArrayList<>();
                try (var result = statement.executeQuery()) { while (result.next()) keys.add(result.getObject(1)); }
                return keys;
            });
        }
        public void sourceKey(String key) { this.sourceKey = key; }

        private final TableMappingRes table;
        private final List<String> columns;
        private final String qualifiedTable;
        private final String keyColumn;
        private final String keyColumnType;
        private final List<String> conflictColumns;
        /** Declared type per destination column, for the cast below. */
        private final Map<String, String> typeByColumn = new HashMap<>();

        private Session(JdbcTemplate jdbc, String defaultSchema, TableMappingRes table,
                        List<String> destinationColumns, List<SchemaColumnRes> destinationSchema) {
            this.jdbc = jdbc;
            this.schema = table.getDestinationSchema() == null || table.getDestinationSchema().isBlank() ? defaultSchema : table.getDestinationSchema();
            this.table = table;
            this.columns = destinationColumns;
            this.qualifiedTable = qualify(defaultSchema, table.getDestinationSchema(),
                    table.getDestinationTable());

            destinationSchema.forEach(column ->
                    typeByColumn.put(column.getColumnName().toLowerCase(Locale.ROOT),
                            column.getDataType()));

            List<SchemaColumnRes> primaryKeys = destinationSchema.stream()
                    .filter(SchemaColumnRes::isPrimaryKey)
                    .toList();
            // RETURNING needs one column to bring back. A composite primary key is returned as the
            // first part only, which is why the identity map stores a key as text - a composite
            // destination key is a JSON array there, written by the caller rather than guessed here.
            this.keyColumn = primaryKeys.size() == 1 ? primaryKeys.get(0).getColumnName() : null;
            this.keyColumnType = primaryKeys.size() == 1 ? primaryKeys.get(0).getDataType() : null;

            // What UPSERT keys its ON CONFLICT on: the profile's key columns when it names them,
            // otherwise the destination's primary key.
            List<String> keys = splitCsv(table.getKeyColumns());
            this.conflictColumns = keys.isEmpty()
                    ? primaryKeys.stream().map(SchemaColumnRes::getColumnName).toList()
                    : keys;
        }

        /**
         * Writes one row.
         *
         * @throws RowValueException carrying a category, so a failed record says what kind of
         *                           failure it was rather than only quoting the database
         */
        public Written write(Map<String, Object> values) {
            if (ledger == null) throw new IllegalStateException("Destination execution journal is required.");
            return ledger.write(executionId, table.getId(), sourceKey, schema, table.getDestinationTable(), keyColumn, () -> writeRow(values));
        }

        private Written writeRow(Map<String, Object> values) {
            try {
                return switch (table.getWriteMode()) {
                    case INSERT, INSERT_WITH_IDS -> insert(values);
                    case UPDATE -> update(values);
                    case UPSERT -> upsert(values);
                };
            } catch (DuplicateKeyException e) {
                // §10 - colliding with a row already in the destination is a configured decision,
                // not necessarily a failure.
                if (table.getDuplicateAction() == DuplicateAction.SKIP) {
                    return Written.skip();
                }
                throw new RowValueException(MigrationErrorCategory.CONSTRAINT,
                        "A row with this key is already in " + table.getDestinationTable() + ".",
                        null, sqlState(e));
            } catch (DataAccessException e) {
                throw new RowValueException(categoryOf(e), rootMessage(e), null, sqlState(e));
            }
        }

        private Written insert(Map<String, Object> values) {
            List<String> present = presentColumns(values);
            if (present.isEmpty()) {
                throw new RowValueException(MigrationErrorCategory.SCHEMA,
                        "Nothing to write - no mapped column produced a value.");
            }
            String sql = "insert into %s (%s) values (%s)%s".formatted(
                    qualifiedTable,
                    present.stream().map(Session::quote).reduce((a, b) -> a + ", " + b).orElse(""),
                    present.stream().map(column -> placeholder(column, values.get(column)))
                            .reduce((a, b) -> a + ", " + b).orElse(""),
                    keyColumn == null ? "" : " returning " + quote(keyColumn));

            Object[] arguments = present.stream().map(values::get).toArray();
            if (keyColumn == null) {
                jdbc.update(sql, arguments);
                return new Written(true, false, null, null);
            }
            Object key = returning(sql, arguments).getFirst();
            return new Written(true, false, key == null ? null : String.valueOf(key), keyColumnType);
        }

        private Written update(Map<String, Object> values) {
            List<String> keys = conflictColumns;
            List<String> assignments = presentColumns(values).stream()
                    .filter(column -> !keys.contains(column))
                    .toList();
            if (assignments.isEmpty() || keys.isEmpty()) {
                throw new RowValueException(MigrationErrorCategory.SCHEMA,
                        "An update needs both key columns and something to set.");
            }
            String sql = "update %s set %s where %s%s".formatted(
                    qualifiedTable,
                    assignments.stream()
                            .map(column -> quote(column) + " = " + placeholder(column, values.get(column)))
                            .reduce((a, b) -> a + ", " + b).orElse(""),
                    keys.stream()
                            .map(column -> quote(column) + " = " + placeholder(column, values.get(column)))
                            .reduce((a, b) -> a + " and " + b).orElse(""),
                    keyColumn == null ? "" : " returning " + quote(keyColumn));

            List<Object> arguments = new ArrayList<>();
            assignments.forEach(column -> arguments.add(values.get(column)));
            keys.forEach(column -> arguments.add(values.get(column)));

            if (keyColumn == null) {
                int affected = jdbc.update(sql, arguments.toArray());
                return matched(affected);
            }
            List<Object> returned = returning(sql, arguments.toArray());
            if (returned.isEmpty()) {
                // §10 - UPDATE does not insert. A source row with no match in the destination is
                // not an error; it is the mode doing what it says.
                return Written.skip();
            }
            return new Written(false, false, String.valueOf(returned.get(0)), keyColumnType);
        }

        private Written upsert(Map<String, Object> values) {
            List<String> present = presentColumns(values);
            if (conflictColumns.isEmpty()) {
                throw new RowValueException(MigrationErrorCategory.SCHEMA,
                        "An upsert needs key columns to detect the conflict on.");
            }
            List<String> assignments = present.stream()
                    .filter(column -> !conflictColumns.contains(column))
                    .toList();
            // With nothing to update on conflict, `do nothing` is the only valid clause - and it
            // returns no row, which the caller reads as "already there".
            String onConflict = assignments.isEmpty()
                    ? " do nothing"
                    : " do update set " + assignments.stream()
                    .map(column -> quote(column) + " = excluded." + quote(column))
                    .reduce((a, b) -> a + ", " + b).orElse("");

            String sql = "insert into %s (%s) values (%s) on conflict (%s)%s%s".formatted(
                    qualifiedTable,
                    present.stream().map(Session::quote).reduce((a, b) -> a + ", " + b).orElse(""),
                    present.stream().map(column -> placeholder(column, values.get(column)))
                            .reduce((a, b) -> a + ", " + b).orElse(""),
                    conflictColumns.stream().map(Session::quote)
                            .reduce((a, b) -> a + ", " + b).orElse(""),
                    onConflict,
                    keyColumn == null ? "" : " returning " + quote(keyColumn));

            Object[] arguments = present.stream().map(values::get).toArray();
            if (keyColumn == null) {
                return matched(jdbc.update(sql, arguments));
            }
            List<Object> returned = returning(sql, arguments);
            if (returned.isEmpty()) {
                return Written.skip();
            }
            return new Written(true, false, String.valueOf(returned.get(0)), keyColumnType);
        }

        /**
         * §4 - the second pass, filling columns that were left null so a cycle could be written.
         *
         * <p>Keyed on the destination key recorded in the identity map rather than on the source
         * row, because by now the source row's key may bear no relation to the destination's.</p>
         */
        public void fillDeferred(String destinationKey, Map<String, Object> deferredValues) {
            if (keyColumn == null) {
                throw new RowValueException(MigrationErrorCategory.SCHEMA,
                        table.getDestinationTable() + " has no single-column primary key, so a "
                                + "deferred column cannot be filled in afterwards.");
            }
            List<String> present = new ArrayList<>(deferredValues.keySet());
            if (present.isEmpty()) {
                return;
            }
            String sql = "update %s set %s where %s = %s".formatted(
                    qualifiedTable,
                    present.stream()
                            .map(column -> quote(column) + " = "
                                    + placeholder(column, deferredValues.get(column)))
                            .reduce((a, b) -> a + ", " + b).orElse(""),
                    quote(keyColumn), placeholder(keyColumn, destinationKey));
            List<Object> arguments = new ArrayList<>();
            present.forEach(column -> arguments.add(deferredValues.get(column)));
            arguments.add(destinationKey);
            try {
                jdbc.update(sql, arguments.toArray());
            } catch (DataAccessException e) {
                throw new RowValueException(categoryOf(e), rootMessage(e), null, sqlState(e));
            }
        }

        /**
         * §10 "Sequence handling" - a serial column's sequence does not advance when a value is
         * supplied explicitly, so after an insert-with-ids the next ordinary insert collides with a
         * migrated row. This resynchronises it once the table is done.
         */
        public void resetSequence() {
            if (keyColumn == null || !table.isResetSequence() || table.getWriteMode() != WriteMode.INSERT_WITH_IDS) {
                return;
            }
            // pg_get_serial_sequence returns null for a key that is not backed by a sequence, and
            // setval on null is a no-op - so a natural key needs no special case here.
            jdbc.queryForList("""
                    select setval(
                        pg_get_serial_sequence(?, ?),
                        coalesce((select max(%s) from %s), 1),
                        true)
                    where pg_get_serial_sequence(?, ?) is not null
                    """.formatted(quote(keyColumn), qualifiedTable),
                    qualifiedTable, keyColumn, qualifiedTable, keyColumn);
        }

        /** True when this pairing can report the key it wrote, which the identity map needs. */
        public boolean returnsKey() {
            return keyColumn != null;
        }

        public String keyColumnType() {
            return keyColumnType;
        }

        // --- helpers -----------------------------------------------------------------------------

        /**
         * The columns actually being written.
         *
         * <p>A column the mapping produced no entry for is left out of the statement entirely rather
         * than set to null, so the destination's own default applies. Writing an explicit null
         * would override a default, which is the opposite of what leaving a column unmapped means.</p>
         */
        private List<String> presentColumns(Map<String, Object> values) {
            return columns.stream().filter(values::containsKey).toList();
        }

        private Written matched(int affected) {
            return affected > 0 ? new Written(true, false, null, null) : Written.skip();
        }

        /**
         * {@code ?} or {@code cast(? as uuid)} - the placeholder for one bound value.
         *
         * <p>This exists because of the identity map. Destination keys are stored there as
         * <b>text</b> with their declared type beside them, which is the whole reason a {@code uuid}
         * destination can be fed from a {@code bigint} source: types stop mattering in the map. They
         * start mattering again here, at the point of writing, where PostgreSQL refuses a
         * {@code character varying} parameter for a {@code uuid} column - strictly, and rightly.</p>
         *
         * <p>So a String bound to a column that is not a string column is cast explicitly. That also
         * covers the ordinary text-source cases - a date or a number arriving as text from a legacy
         * system - which would otherwise fail the same way.</p>
         *
         * <p>Nothing is cast when the value is already typed, when the column is a text type, or
         * when the declared type is one SQL cannot name directly: {@code USER-DEFINED} is what
         * {@code information_schema} calls an enum or a domain, and it is not a castable type name.</p>
         */
        private String placeholder(String column, Object value) {
            if (!(value instanceof String)) {
                return "?";
            }
            String type = typeByColumn.get(column.toLowerCase(Locale.ROOT));
            if (type == null) {
                return "?";
            }
            String normalised = type.toLowerCase(Locale.ROOT);
            if (TEXT_TYPES.contains(normalised) || !CASTABLE.matcher(normalised).matches()) {
                return "?";
            }
            return "cast(? as " + normalised + ")";
        }

        private static String quote(String identifier) {
            return "\"" + identifier.replace("\"", "\"\"") + "\"";
        }

        private static String qualify(String defaultSchema, String schema, String table) {
            return quote(schema == null || schema.isBlank() ? defaultSchema : schema)
                    + "." + quote(table);
        }

        private static List<String> splitCsv(String value) {
            if (value == null) {
                return List.of();
            }
            return Arrays.stream(value.split(","))
                    .map(String::strip)
                    .filter(part -> !part.isEmpty())
                    .toList();
        }
    }

    /**
     * The category behind a PostgreSQL error, from its SQLSTATE.
     *
     * <p>The class of the code, not the message: messages are localised and change between
     * versions, while {@code 23} has meant "integrity constraint violation" for as long as there has
     * been a standard. This is what lets a failed-record screen group four thousand failures into
     * "constraint" and "type" rather than four thousand sentences.</p>
     */
    private static MigrationErrorCategory categoryOf(DataAccessException error) {
        String state = sqlState(error);
        if (state == null) {
            return MigrationErrorCategory.CONSTRAINT;
        }
        return switch (state.substring(0, Math.min(2, state.length())).toUpperCase(Locale.ROOT)) {
            case "22" -> MigrationErrorCategory.TYPE;        // data exception
            case "23" -> MigrationErrorCategory.CONSTRAINT;  // integrity constraint violation
            case "42" -> MigrationErrorCategory.SCHEMA;      // syntax error or access rule violation
            case "08", "53", "57", "58" -> MigrationErrorCategory.CONNECTION;
            default -> MigrationErrorCategory.CONSTRAINT;
        };
    }

    private static String sqlState(DataAccessException error) {
        Throwable cause = error;
        while (cause != null) {
            if (cause instanceof SQLException sqlException) {
                return sqlException.getSQLState();
            }
            cause = cause.getCause();
        }
        return null;
    }

    /**
     * The database's own sentence, without the framework's wrapper.
     *
     * <p>PostgreSQL's message is the useful part - "value too long for type character varying(20)"
     * names the problem exactly - while Spring's wrapper prefixes it with the whole statement, which
     * on a forty-column insert buries it.</p>
     */
    private static String rootMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        String message = cause.getMessage();
        if (message == null) {
            return error.getClass().getSimpleName();
        }
        // Postgres appends Detail/Hint/Position blocks; the first line is the finding itself.
        int newline = message.indexOf('\n');
        return newline > 0 ? message.substring(0, newline).strip() : message.strip();
    }

    private static String schemaOf(DbConnection connection) {
        String schema = connection.getSchemaName();
        return schema == null || schema.isBlank() ? "public" : schema;
    }
}
