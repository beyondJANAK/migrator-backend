package com.migrator.app.service.migration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.migrator.app.core.exception.BadRequestException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/** Recovery journal committed in the same database transaction as each destination write. */
public final class DestinationLedger {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final TransactionTemplate batchTransaction;
    public DestinationLedger(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(Objects.requireNonNull(jdbc.getDataSource())));
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
        batchTransaction = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        batchTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
    public <T> T batch(Supplier<T> work) { return batchTransaction.execute(status -> work.get()); }
    public void initialize() {
        jdbc.execute("create schema if not exists _migrator");
        jdbc.execute("""
            create table if not exists _migrator.executions (
                execution_id varchar(36) primary key, rollback_started boolean not null default false, deleted_rows bigint not null default 0)
            """);
        jdbc.execute("alter table _migrator.executions add column if not exists deleted_rows bigint not null default 0");
        jdbc.execute("""
            create table if not exists _migrator.execution_rows (
                execution_id varchar(36) not null references _migrator.executions,
                mapping_id bigint not null, source_key text not null,
                schema_name text not null, table_name text not null, key_column text,
                destination_key text, key_type text, inserted boolean not null,
                skipped boolean not null, rolled_back boolean not null default false,
                primary key(execution_id, mapping_id, source_key))
            """);
    }
    public DestinationWriter.Written write(String execution, long mapping, String sourceKey,
            String schema, String table, String keyColumn, Supplier<DestinationWriter.Written> operation) {
        if (sourceKey == null) throw new BadRequestException("A stable source key is required for recovery.");
        return transaction.execute(status -> {
            jdbc.update("insert into _migrator.executions(execution_id) values (?) on conflict do nothing", execution);
            Boolean stopped = jdbc.queryForObject("select rollback_started from _migrator.executions where execution_id=? for update", Boolean.class, execution);
            if (Boolean.TRUE.equals(stopped)) throw new BadRequestException("Rollback has started; this execution cannot write again.");
            List<DestinationWriter.Written> existing = jdbc.query("""
                select inserted, skipped, destination_key, key_type from _migrator.execution_rows
                where execution_id=? and mapping_id=? and source_key=?
                """, (rs, n) -> new DestinationWriter.Written(rs.getBoolean(1), rs.getBoolean(2), rs.getString(3), rs.getString(4)), execution, mapping, sourceKey);
            if (!existing.isEmpty()) return existing.getFirst();
            Object savepoint = status.createSavepoint();
            DestinationWriter.Written result;
            try { result = operation.get(); }
            catch (RuntimeException e) { status.rollbackToSavepoint(savepoint); throw e; }
            // A duplicate configured as SKIP may have aborted PostgreSQL's transaction.
            if (result.skipped()) status.rollbackToSavepoint(savepoint);
            status.releaseSavepoint(savepoint);
            jdbc.update("""
                insert into _migrator.execution_rows(execution_id,mapping_id,source_key,schema_name,table_name,key_column,destination_key,key_type,inserted,skipped)
                values (?,?,?,?,?,?,?,?,?,?)
                """, execution,mapping,sourceKey,schema,table,keyColumn,result.destinationKey(),result.destinationKeyType(),result.inserted(),result.skipped());
            return result;
        });
    }
    public long count(String execution, long mapping) {
        if (!exists()) return 0;
        return jdbc.queryForObject("select count(*) from _migrator.execution_rows where execution_id=? and mapping_id=? and inserted and not skipped and not rolled_back", Long.class,execution,mapping);
    }
    public long totalDeleted(String execution) {
        return jdbc.queryForObject("select deleted_rows from _migrator.executions where execution_id=?",Long.class,execution);
    }
    public boolean rollbackStarted(String execution) {
        if (!exists()) return false;
        return Boolean.TRUE.equals(jdbc.query("select rollback_started from _migrator.executions where execution_id=?",rs -> rs.next() && rs.getBoolean(1),execution));
    }
    private boolean exists() { return jdbc.queryForObject("select to_regclass('_migrator.execution_rows') is not null",Boolean.class); }
    public void beginRollback(String execution) {
        transaction.executeWithoutResult(status -> {
            jdbc.update("insert into _migrator.executions(execution_id,rollback_started) values (?,true) on conflict(execution_id) do update set rollback_started=true", execution);
        });
    }
    public long rollback(String execution, long mapping) {
        long deleted = 0;
        while (true) {
            long[] batch = transaction.execute(status -> {
                var rows = jdbc.queryForList("select * from _migrator.execution_rows where execution_id=? and mapping_id=? and inserted and not skipped and not rolled_back limit 1000 for update", execution,mapping);
                if (rows.isEmpty()) return new long[]{0,0};
                var first = rows.getFirst();
                String schema = (String)first.get("schema_name"), table = (String)first.get("table_name"), column = (String)first.get("key_column");
                if (column == null) throw new BadRequestException("The journal has no deletable primary key.");
                var keys = new ArrayList<Map<String,Object>>();
                for (var row : rows) {
                    if (!Objects.equals(schema,row.get("schema_name")) || !Objects.equals(table,row.get("table_name"))
                            || !Objects.equals(column,row.get("key_column")) || row.get("destination_key") == null)
                        throw new BadRequestException("Inconsistent rollback journal entries.");
                    keys.add(Map.of(column,row.get("destination_key")));
                }
                String encoded;
                try { encoded = new ObjectMapper().writeValueAsString(keys); }
                catch (JsonProcessingException e) { throw new IllegalStateException(e); }
                String qualified = quote(schema)+"."+quote(table);
                // Populate the table's actual key type so PostgreSQL can use its primary-key index.
                long affected = jdbc.update("delete from " + qualified + " as target using jsonb_populate_recordset(null::" + qualified
                    + ", cast(? as jsonb)) as recorded where target." + quote(column) + " = recorded." + quote(column), encoded);
                jdbc.batchUpdate("update _migrator.execution_rows set rolled_back=true where execution_id=? and mapping_id=? and source_key=?",
                    rows, 1000, (statement,row) -> { statement.setString(1,execution);statement.setLong(2,mapping);statement.setString(3,(String)row.get("source_key")); });
                jdbc.update("update _migrator.executions set deleted_rows=deleted_rows+? where execution_id=?",affected,execution);
                return new long[]{rows.size(),affected};
            });
            deleted += batch[1];
            if (batch[0] == 0) return deleted;
        }
    }
    private static String quote(String value) { return "\"" + value.replace("\"","\"\"") + "\""; }
}
