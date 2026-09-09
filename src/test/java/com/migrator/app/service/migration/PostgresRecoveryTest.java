package com.migrator.app.service.migration;

import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.enums.profile.DuplicateAction;
import com.migrator.app.enums.profile.WriteMode;
import com.migrator.app.service.connection.DynamicDataSourceService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Runs only against an explicitly supplied disposable PostgreSQL database. */
@EnabledIfEnvironmentVariable(named="MIGRATOR_TEST_JDBC_URL",matches=".+")
class PostgresRecoveryTest {
    private JdbcTemplate jdbc;
    private DestinationLedger ledger;
    private String execution;
    @BeforeEach void setup() {
        var source=new DriverManagerDataSource(System.getenv("MIGRATOR_TEST_JDBC_URL"),"postgres","migrator-test-only");
        jdbc=new JdbcTemplate(source); ledger=new DestinationLedger(jdbc); ledger.initialize();
        execution=UUID.randomUUID().toString();
        jdbc.execute("create table if not exists public.recovery_test(id bigserial primary key, value text unique)");
        jdbc.execute("create schema if not exists alternative");
        jdbc.execute("create table if not exists alternative.recovery_test(id bigserial primary key, value text unique)");
    }
    private DestinationWriter.Written insert(String schema,String value) {
        Long id=jdbc.queryForObject("insert into "+schema+".recovery_test(value) values (?) returning id",Long.class,value);
        return new DestinationWriter.Written(true,false,id.toString(),"bigint");
    }
    @Test void destinationCommitSurvivesMissingApplicationCheckpointAndReplaysOnce() {
        var first=ledger.write(execution,1,"source-1","public","recovery_test","id",()->insert("public",execution));
        // A fresh session represents a process restart with no application checkpoint or identity map.
        var restarted=new DestinationLedger(jdbc);
        var replay=restarted.write(execution,1,"source-1","public","recovery_test","id",()->{fail("Must not insert twice");return null;});
        assertEquals(first,replay);
        assertEquals(1,jdbc.queryForObject("select count(*) from public.recovery_test where value=?",Integer.class,execution));
    }
    @Test void exceptionBeforeJournalCommitRollsBackDestinationAndNextRowCanWrite() {
        assertThrows(IllegalStateException.class,()->ledger.write(execution,1,"bad","public","recovery_test","id",()->{insert("public",execution);throw new IllegalStateException("Simulated crash before commit");}));
        assertEquals(0,jdbc.queryForObject("select count(*) from public.recovery_test where value=?",Integer.class,execution));
        assertNotNull(ledger.write(execution,1,"good","public","recovery_test","id",()->insert("public",execution)));
    }
    @Test void rollbackUsesRecordedSchemaAndResumesAfterMissingApplicationAcknowledgement() {
        var result=ledger.write(execution,1,"source-1","alternative","recovery_test","id",()->insert("alternative",execution));
        jdbc.update("insert into public.recovery_test(id,value) values (?,?) on conflict(id) do nothing",Long.valueOf(result.destinationKey()),"untouched-"+execution);
        ledger.beginRollback(execution);
        assertEquals(1,ledger.rollback(execution,1));
        assertEquals(0,new DestinationLedger(jdbc).rollback(execution,1));
        assertTrue(ledger.rollbackStarted(execution));
        assertEquals(1,jdbc.queryForObject("select count(*) from public.recovery_test where id=?",Integer.class,Long.valueOf(result.destinationKey())));
        assertThrows(RuntimeException.class,()->ledger.write(execution,1,"new","alternative","recovery_test","id",()->insert("alternative","forbidden-"+execution)));
    }
    @Test void canonicalKeysAndPrintableRollbackMarkerCanBePersisted() {
        var identity=new IdentityMapService(null);
        String encoded=identity.text(Arrays.asList(null,"", "\\u001f", "\u001f", "\u0000"));
        jdbc.execute("create table if not exists public.identity_encoding(value text)");
        jdbc.update("insert into public.identity_encoding(value) values (?)",encoded);
        jdbc.update("insert into public.identity_encoding(value) values (?)",IdentityMapService.ROLLBACK_ENTITY_PREFIX+"table");
        assertTrue(encoded.startsWith("v2:"));
    }
    @Test void freshSchemaAndBaselineUpgradeAreVersionedAndRepeatable() {
        String schema="upgrade_"+execution.replace("-","");
        var flyway=Flyway.configure().dataSource(jdbc.getDataSource()).schemas(schema).defaultSchema(schema)
            .locations("classpath:db/migration").target("1").load();
        flyway.migrate();
        jdbc.update("insert into "+schema+".users(id,username,email,password_hash) values (1,'legacy','legacy@test','hashed')");
        var latest=Flyway.configure().dataSource(jdbc.getDataSource()).schemas(schema).defaultSchema(schema).locations("classpath:db/migration").load();
        assertEquals(2,latest.migrate().migrationsExecuted);
        assertEquals(0,latest.migrate().migrationsExecuted);
        assertEquals(0L,jdbc.queryForObject("select session_version from "+schema+".users where id=1",Long.class));
        latest.validate();
    }

    @Test void batchUsesSavepointsSoDuplicateSkipDoesNotPoisonLaterRows() {
        var pools=Mockito.mock(DynamicDataSourceService.class);
        Mockito.when(pools.jdbcTemplate(ArgumentMatchers.any())).thenReturn(jdbc);
        var writer=new DestinationWriter(pools);
        var mapping=TableMappingRes.builder().id(22L).destinationTable("recovery_test")
            .writeMode(WriteMode.INSERT).duplicateAction(DuplicateAction.SKIP).build();
        var schema=List.of(SchemaColumnRes.builder().columnName("id").dataType("bigint").primaryKey(true).build(),
            SchemaColumnRes.builder().columnName("value").dataType("text").build());
        var session=writer.open(DbConnection.builder().schemaName("public").build(),mapping,List.of("value"),schema).execution(execution);
        session.batch(()->{
            session.sourceKey("one"); assertFalse(session.write(Map.of("value",execution)).skipped());
            session.sourceKey("two"); assertTrue(session.write(Map.of("value",execution)).skipped());
            session.sourceKey("three"); assertFalse(session.write(Map.of("value",execution+"-next")).skipped());
            return null;
        });
        assertEquals(2,ledger.count(execution,22));
    }
    @Test void interruptedBatchRollsBackEveryRowAndItsJournal() {
        assertThrows(IllegalStateException.class,()->ledger.batch(()->{
            ledger.write(execution,1,"one","public","recovery_test","id",()->insert("public",execution));
            throw new IllegalStateException("Interrupted batch");
        }));
        assertEquals(0,ledger.count(execution,1));
        assertEquals(0,jdbc.queryForObject("select count(*) from public.recovery_test where value=?",Integer.class,execution));
    }
    @Test void postgresReadOnlyTransactionBlocksWritesInsideSelect() throws Exception {
        try(var connection=jdbc.getDataSource().getConnection()) {
            connection.setReadOnly(true); connection.setAutoCommit(false);
            try(var statement=connection.createStatement()) {
                var exception=assertThrows(SQLException.class,()->statement.execute("WITH x AS (DELETE FROM public.recovery_test RETURNING *) SELECT * FROM x"));
                assertEquals("25006",exception.getSQLState());
            } finally { connection.rollback(); }
        }
    }
}
