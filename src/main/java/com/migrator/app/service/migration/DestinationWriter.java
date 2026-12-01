package com.migrator.app.service.migration;

import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import com.migrator.app.enums.profile.DuplicateAction;
import com.migrator.app.enums.profile.KeyStrategy;
import com.migrator.app.enums.profile.WriteMode;
import com.migrator.app.service.connection.DynamicDataSourceService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlTypeValue;
import org.springframework.jdbc.core.StatementCreatorUtils;
import org.springframework.stereotype.Component;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import static com.migrator.app.core.utils.common.StringUtils.splitCsvStripped;

@Component
@RequiredArgsConstructor
public class DestinationWriter {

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

    public void assertExecutionWritable(MigrationRun run, DbConnection destination) {
        if (run.getRolledBackAt() != null || new DestinationLedger(dataSourceService.jdbcTemplate(destination)).rollbackStarted(run.getExecutionId()))
            throw new BadRequestException("Rollback has started; this run cannot resume or retry.");
    }

    public Session open(DbConnection destination, TableMappingRes table,
                        List<String> destinationColumns,
                        List<SchemaColumnRes> destinationSchema) {
        return new Session(
                dataSourceService.jdbcTemplate(destination),
                schemaOf(destination),
                table,
                destinationColumns,
                destinationSchema);
    }

    /** One table pairing's write path. */
    public static final class Session {

        private final JdbcTemplate jdbc;
        private DestinationLedger ledger;
        private String executionId;
        private String sourceKey;
        private final String schema;
        public Session execution(String id) {
            this.executionId = Objects.requireNonNull(id);
            this.ledger = new DestinationLedger(jdbc);
            ledger.initialize();
            return this;
        }
        private final Map<String, PreparedStatement> statements = new LinkedHashMap<>();
        public <T> T batch(Supplier<T> work) {
            try { return ledger.batch(work); }
            finally {
                for (var statement : statements.values()) try { statement.close(); } catch (SQLException ignored) { }
                statements.clear();
            }
        }
        private List<Object> returning(String sql, Object[] arguments) {
            return jdbc.execute((ConnectionCallback<List<Object>>) connection -> {
                PreparedStatement statement = statements.get(sql);
                if (statement == null || statement.isClosed()) {
                    if (statements.size() >= 64) {
                        var first = statements.keySet().iterator().next();
                        statements.remove(first).close();
                    }
                    statement = connection.prepareStatement(sql);
                    statements.put(sql, statement);
                }
                statement.clearParameters();
                for (int i=0; i<arguments.length; i++) StatementCreatorUtils.setParameterValue(
                    statement, i+1, SqlTypeValue.TYPE_UNKNOWN, arguments[i]);
                List<Object> keys = new ArrayList<>();
                try (var result = statement.executeQuery()) { while (result.next()) keys.add(result.getObject(1)); }
                return keys;
            });
        }
        public void sourceKey(String key) { this.sourceKey = key; }

        private final TableMappingRes table;
        private List<String> columns;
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

            // A derived key is supplied by the run rather than mapped from a column, so it is not
            // in the caller's list and would otherwise be dropped when the insert is assembled.
            if (table.getEffectiveKeyStrategy() == KeyStrategy.DETERMINISTIC_UUID
                    && keyColumn != null && !this.columns.contains(keyColumn)) {
                List<String> withKey = new ArrayList<>(this.columns);
                withKey.add(keyColumn);
                this.columns = List.copyOf(withKey);
            }

            // What UPSERT keys its ON CONFLICT on: the profile's key columns when it names them,
            // otherwise the destination's primary key.
            List<String> keys = splitCsvStripped(table.getKeyColumns());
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
        /** The destination's single primary-key column, or null when it has none or several. */
        public String keyColumn() {
            return keyColumn;
        }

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

        private List<String> presentColumns(Map<String, Object> values) {
            return columns.stream().filter(values::containsKey).toList();
        }

        private Written matched(int affected) {
            return affected > 0 ? new Written(true, false, null, null) : Written.skip();
        }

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

    }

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
