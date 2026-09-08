package com.migrator.app.service.migration;

import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.profile.SourceJoinRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.enums.profile.SourceKind;
import com.migrator.app.service.migration.source.SourceHandle;
import com.migrator.app.service.migration.source.SourceReader;
import com.migrator.app.service.connection.DynamicDataSourceService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the source a batch at a time, resumably (platform review §17).
 *
 * <p><b>Keyset, never OFFSET.</b> {@code offset 500000} makes PostgreSQL walk half a million rows
 * it has already returned before producing the next one, so a large table gets slower the further
 * into it a run gets - the last batch of a ten-million-row table costs a scan of ten million rows.
 * Worse, any insert into the source while the run is going shifts the window, and rows are silently
 * skipped. Asking for {@code where id > ?} instead is an index seek whose cost does not change, and
 * it is stable under concurrent writes.</p>
 *
 * <p>It is also the checkpoint. The last key of a committed batch is written on the run's table row,
 * and a resume continues from strictly after it - which is why a pause survives an application
 * restart rather than only a parked thread.</p>
 *
 * <p>A table with no single-column primary key cannot be read this way, and this class says so
 * rather than pretending: {@link #keyColumnFor} returns null, and the caller reads the table in one
 * pass instead. That path works and is not resumable mid-table, which preflight warns about.</p>
 */
@Component
@RequiredArgsConstructor
public class KeysetSourceReader implements SourceReader {

    @Override
    public SourceKind kind() {
        return SourceKind.DATABASE;
    }

    @Override
    public List<String> listDatasets(SourceHandle source) {
        return dataSourceService.listTables(source.requireConnection()).stream()
                .map(com.migrator.app.dto.res.connection.SchemaTableRes::getTableName)
                .toList();
    }

    @Override
    public List<SchemaColumnRes> describe(SourceHandle source, String dataset) {
        return dataSourceService.listColumns(source.requireConnection(), dataset);
    }


    private final DynamicDataSourceService dataSourceService;

    /**
     * The column a keyset read walks, or null when the table has no single-column primary key.
     *
     * <p>Only a single column, deliberately. A composite keyset is expressible - a row-value
     * comparison - but it needs every part to be non-null and to sort consistently, and getting it
     * subtly wrong skips rows silently. The single-column case covers nearly every real table, and
     * the fallback for the rest is honest about what it gives up.</p>
     */
    @Override
    public String keyColumnFor(SourceHandle source, TableMappingRes table,
                               List<SchemaColumnRes> schema) {
        return keyColumnFor(schema);
    }

    /** The same question without a source, for callers that already hold only the schema. */
    public String keyColumnFor(List<SchemaColumnRes> sourceSchema) {
        List<SchemaColumnRes> keys = sourceSchema.stream()
                .filter(SchemaColumnRes::isPrimaryKey)
                .toList();
        return keys.size() == 1 ? keys.get(0).getColumnName() : null;
    }

    /**
     * The key column's declared type, so the checkpoint can be compared in it.
     *
     * <p>Needed because the checkpoint is stored as text - one column has to serve a {@code bigint}
     * key, a {@code uuid} key and a natural string key - and comparing it as text is not an option;
     * see {@link #read}.</p>
     */
    private String keyTypeOf(List<SchemaColumnRes> sourceSchema, String keyColumn) {
        return sourceSchema.stream()
                .filter(column -> column.getColumnName().equalsIgnoreCase(keyColumn))
                .map(SchemaColumnRes::getDataType)
                .findFirst()
                .orElse(null);
    }

    /**
     * The next batch after {@code afterKey}, or the whole table when there is no key column.
     *
     * @param afterKey the last key already committed, as text; null starts at the beginning
     */
    @Override
    public Batch read(SourceHandle handle, TableMappingRes table,
                      Map<String, List<SchemaColumnRes>> schemaByTable,
                      String keyColumn, String afterKey, int batchSize) {
        DbConnection source = handle.requireConnection();
        JdbcTemplate jdbc = dataSourceService.jdbcTemplate(source);
        String defaultSchema = schemaOf(source);
        String baseAlias = table.getSourceTable();

        Projection projection = project(table, schemaByTable, defaultSchema);
        if (projection.isEmpty()) {
            return Batch.empty(afterKey);
        }

        StringBuilder sql = new StringBuilder(projection.selectFrom());
        List<Object> arguments = new ArrayList<>();

        if (keyColumn != null) {
            String qualified = quote(baseAlias) + "." + quote(keyColumn);
            String keyType = keyTypeOf(schemaByTable.getOrDefault(table.getSourceTable(), List.of()),
                    keyColumn);

            if (afterKey != null) {
                // The checkpoint is cast to the column's type, never the column to text.
                //
                // Casting the column instead - `where id::text > ?` - is the obvious way to make one
                // statement serve a bigint, a uuid and a natural key, and it is wrong twice over. It
                // makes the predicate unindexable, so every batch becomes a sequential scan and a
                // sort of the whole table: precisely the degradation keyset paging exists to avoid,
                // reintroduced by the code meant to implement it. And it orders lexicographically,
                // so '10000' sorts before '2' - correct, since it is still a total order, but
                // baffling to anyone reading a checkpoint.
                sql.append(" where ").append(qualified).append(" > ")
                        .append(castable(keyType) ? "cast(? as " + keyType + ")" : "?");
                arguments.add(afterKey);
            }
            // The order is what makes the comparison above mean "the next ones". Without it the
            // database may return rows in any order and a keyset walk both skips and repeats.
            sql.append(" order by ").append(qualified);
            sql.append(" limit ?");
            arguments.add(batchSize);
        }

        if (keyColumn == null) {
            sql.append(" limit ?"); arguments.add(Math.min(batchSize, 10_000) + 1);
        }
        List<Map<String, Object>> rows =
                jdbc.query(sql.toString(), KeysetSourceReader::toRow, arguments.toArray());

        if (keyColumn == null && rows.size() > Math.min(batchSize, 10_000))
            throw new IllegalArgumentException("A bounded read requires a source primary key for this table.");
        String lastKey = afterKey;
        if (keyColumn != null && !rows.isEmpty()) {
            Object value = rows.get(rows.size() - 1).get(keyColumn);
            lastKey = value == null ? afterKey : String.valueOf(value);
        }
        return new Batch(rows, lastKey);
    }

    /**
     * A cheap look at real rows, for the dry run and the mapping preview.
     *
     * <p><b>Deliberately unordered.</b> The keyset read above orders because it has to resume; a
     * sample must not, because ordering a ten-million-row table to decide which rows count as
     * "first" costs a sort of the whole table for a preview whose rows are equally representative
     * either way. The limit is a bind parameter, as everywhere else here.</p>
     */
    @Override
    public List<Map<String, Object>> sample(SourceHandle handle, TableMappingRes table,
                                            Map<String, List<SchemaColumnRes>> schemaByTable,
                                            int limit) {
        DbConnection source = handle.requireConnection();
        Projection projection = project(table, schemaByTable, schemaOf(source));
        if (projection.isEmpty()) {
            return List.of();
        }
        return dataSourceService.jdbcTemplate(source)
                .query(projection.selectFrom() + " limit ?", KeysetSourceReader::toRow, limit);
    }

    /**
     * The select list and from clause for one mapping, joins included.
     *
     * <p>Shared by the resumable read and the sample so the two cannot drift: a preview that
     * projected columns differently from the run it is previewing would be worse than no preview.
     * It was two near-identical copies in two classes before this, which is exactly how that
     * divergence happens.</p>
     */
    private record Projection(List<String> selects, String from) {

        boolean isEmpty() {
            return selects.isEmpty();
        }

        String selectFrom() {
            return "select %s from %s".formatted(String.join(", ", selects), from);
        }
    }

    /**
     * Columns are listed explicitly rather than selected with {@code *}.
     *
     * <p>With a join that matters: two tables both having an {@code id} would come back as two
     * columns with the same label, JDBC would hand back whichever it read last, and the mapping
     * would silently read the wrong one. Naming each joined column {@code alias.column} is also
     * exactly how the column mappings refer to them, so the row arrives keyed as the composer
     * expects.</p>
     */
    private Projection project(TableMappingRes table,
                               Map<String, List<SchemaColumnRes>> schemaByTable,
                               String defaultSchema) {
        String baseAlias = table.getSourceTable();
        List<String> selects = new ArrayList<>();
        for (SchemaColumnRes column : schemaByTable.getOrDefault(table.getSourceTable(), List.of())) {
            selects.add("%s.%s as %s".formatted(quote(baseAlias), quote(column.getColumnName()),
                    quote(column.getColumnName())));
        }

        StringBuilder from = new StringBuilder(qualify(defaultSchema, table.getSourceSchema(),
                table.getSourceTable()) + " " + quote(baseAlias));
        for (SourceJoinRes join : joins(table)) {
            for (SchemaColumnRes column : schemaByTable.getOrDefault(join.getJoinTable(), List.of())) {
                selects.add("%s.%s as %s".formatted(quote(join.getAlias()),
                        quote(column.getColumnName()),
                        quote(join.getAlias() + "." + column.getColumnName())));
            }
            from.append(" ").append(join.getJoinType().name()).append(" join ")
                    .append(qualify(defaultSchema, join.getJoinSchema(), join.getJoinTable()))
                    .append(" ").append(quote(join.getAlias()))
                    .append(" on ").append(onClause(baseAlias, join));
        }
        return new Projection(selects, from.toString());
    }

    /** One JDBC row as a map keyed by column label - the shape the whole engine consumes. */
    private static Map<String, Object> toRow(java.sql.ResultSet rs, int rowNum)
            throws java.sql.SQLException {
        Map<String, Object> row = new LinkedHashMap<>();
        for (int index = 1; index <= rs.getMetaData().getColumnCount(); index++) {
            row.put(rs.getMetaData().getColumnLabel(index), rs.getObject(index));
        }
        return row;
    }

    /** How many rows the whole table holds, from the planner's statistics rather than a count. */
    @Override
    public long estimateRows(SourceHandle handle, TableMappingRes table) {
        DbConnection source = handle.requireConnection();
        try {
            return dataSourceService.listTables(source).stream()
                    .filter(candidate -> candidate.getTableName()
                            .equalsIgnoreCase(table.getSourceTable()))
                    .mapToLong(candidate -> candidate.getEstimatedRows())
                    .findFirst()
                    .orElse(0L);
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    // --- internals -------------------------------------------------------------------------------

    private List<SourceJoinRes> joins(TableMappingRes table) {
        return table.getSourceJoins() == null ? List.of() : table.getSourceJoins();
    }

    /**
     * {@code base.col = alias.col}, from the stored pairs.
     *
     * <p>Each half is validated as a plain identifier before it is quoted, even though the profile
     * refused anything else on save: this builds SQL, and a guard that ran once when the row was
     * written is not a guarantee about the row being read now.</p>
     */
    private String onClause(String baseAlias, SourceJoinRes join) {
        List<String> conditions = new ArrayList<>();
        for (String pair : join.getJoinOn().split(",")) {
            String[] sides = pair.split("=");
            if (sides.length != 2) {
                continue;
            }
            conditions.add("%s.%s = %s.%s".formatted(
                    quote(baseAlias), quote(identifier(sides[0])),
                    quote(join.getAlias()), quote(identifier(sides[1]))));
        }
        // A join with no usable condition would become a cross join, which on two real tables is
        // not a slow query - it is one that never returns.
        return conditions.isEmpty() ? "false" : String.join(" and ", conditions);
    }

    private String identifier(String raw) {
        String value = raw.strip();
        int dot = value.indexOf('.');
        if (dot > 0) {
            value = value.substring(dot + 1);
        }
        if (!value.matches("[A-Za-z_][A-Za-z0-9_$]*")) {
            throw new IllegalArgumentException("\"" + raw.strip() + "\" is not a column name.");
        }
        return value;
    }

    private String qualify(String defaultSchema, String schema, String table) {
        return quote(schema == null || schema.isBlank() ? defaultSchema : schema) + "." + quote(table);
    }

    private String quote(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }

    /**
     * Whether a declared type may be named in a {@code cast(? as ...)}.
     *
     * <p>An allow-list by shape: {@code information_schema} reports ordinary types as plain SQL
     * names, and the two it reports as descriptions rather than types - {@code ARRAY} and
     * {@code USER-DEFINED} - do not match. A key of either would be extraordinary, and falling back
     * to an uncast parameter is safe: PostgreSQL resolves it against the column.</p>
     */
    private boolean castable(String type) {
        return type != null && type.matches("[a-z][a-z ]{0,40}");
    }

    private String schemaOf(DbConnection connection) {
        String schema = connection.getSchemaName();
        return schema == null || schema.isBlank() ? "public" : schema;
    }
}
