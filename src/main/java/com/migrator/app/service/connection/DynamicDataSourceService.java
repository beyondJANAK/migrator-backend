package com.migrator.app.service.connection;

import com.migrator.app.core.crypto.CredentialEncryptionUtil;
import com.migrator.app.dto.res.connection.ConnectionTestRes;
import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.connection.SchemaTableRes;
import com.migrator.app.entity.connection.DbConnection;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class DynamicDataSourceService {

    /** Kept small: many connections may be live at once, and each one costs sockets on a server. */
    private static final int MAX_POOL_SIZE = 4;
    private static final int MIN_IDLE = 0;
    private static final long IDLE_TIMEOUT_MS = 60_000;
    private static final long CONNECTION_TIMEOUT_MS = 10_000;
    /** A test must fail fast - a wrong host would otherwise hang the request for the OS timeout. */
    private static final int TEST_LOGIN_TIMEOUT_SECONDS = 8;

    private final CredentialEncryptionUtil credentialEncryptionUtil;
    private final Map<Long, HikariDataSource> pools = new ConcurrentHashMap<>();

    /**
     * Opens a one-shot connection with the given details and reports what happened. Never throws
     * for a connection failure: "unreachable" is the answer, not an error.
     */
    public ConnectionTestRes test(String host, int port, String database, String username, String password, boolean ssl) {
        long startedAt = System.nanoTime();
        Properties properties = new Properties();
        properties.setProperty("user", username);
        properties.setProperty("password", password == null ? "" : password);
        properties.setProperty("loginTimeout", String.valueOf(TEST_LOGIN_TIMEOUT_SECONDS));
        properties.setProperty("connectTimeout", String.valueOf(TEST_LOGIN_TIMEOUT_SECONDS));
        properties.setProperty("socketTimeout", String.valueOf(TEST_LOGIN_TIMEOUT_SECONDS));
        if (ssl) {
            properties.setProperty("ssl", "true");
            properties.setProperty("sslmode", "require");
        }

        try (Connection connection = DriverManager.getConnection(jdbcUrl(host, port, database), properties)) {
            if (!connection.isValid(TEST_LOGIN_TIMEOUT_SECONDS))
                return new ConnectionTestRes(false, "Connection validation failed.", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt));
            String version = connection.getMetaData().getDatabaseProductName() + " "
                    + connection.getMetaData().getDatabaseProductVersion();
            return new ConnectionTestRes(true, version, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt));
        } catch (SQLException e) {
            // The driver's own message is the useful part ("password authentication failed",
            // "database does not exist"); it names no credential, so it is safe to hand back.
            log.info("Connection test to {}:{}/{} failed: {}", host, port, database, e.getMessage());
            return new ConnectionTestRes(false, e.getMessage(), TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt));
        }
    }

    /** Tables in the connection's schema, for the mapping screens. */
    public List<SchemaTableRes> listTables(DbConnection connection) {
        String schema = schemaOf(connection);
        return jdbcTemplate(connection).query("""
                        select c.relnamespace::regnamespace::text as schema_name,
                               c.relname                          as table_name,
                               greatest(c.reltuples, 0)::bigint   as estimated_rows
                        from pg_class c
                        where c.relkind in ('r', 'p')
                          and c.relnamespace::regnamespace::text = ?
                        order by c.relname
                        """,
                BeanPropertyRowMapper.newInstance(SchemaTableRes.class),
                schema);
    }

    /**
     * Columns of one table, with the primary-key and foreign-key facts the mapping and FK-ordering
     * steps need. Read from {@code information_schema} rather than a driver metadata call so key
     * information arrives in the same round trip as the columns.
     */
    public List<SchemaColumnRes> listColumns(DbConnection connection, String tableName) {
        String schema = schemaOf(connection);
        return jdbcTemplate(connection).query("""
                        select col.column_name,
                               col.data_type,
                               col.is_nullable = 'YES'              as nullable,
                               col.character_maximum_length         as max_length,
                               -- identity_generation is null for an ordinary column, and
                               -- `false or null` is null rather than false, so it is coalesced
                               -- here rather than left to the driver to flatten.
                               (col.is_generated = 'ALWAYS'
                                or coalesce(col.identity_generation, '') = 'ALWAYS') as generated,
                               col.ordinal_position,
                               coalesce(pk.is_pk, false)            as primary_key,
                               fk.references_column
                        from information_schema.columns col
                        left join (
                            select kcu.column_name, true as is_pk
                            from information_schema.table_constraints tc
                            join information_schema.key_column_usage kcu
                              on kcu.constraint_name = tc.constraint_name
                             and kcu.table_schema = tc.table_schema
                            where tc.constraint_type = 'PRIMARY KEY'
                              and tc.table_schema = ? and tc.table_name = ?
                        ) pk on pk.column_name = col.column_name
                        left join (
                            select kcu.column_name,
                                   ccu.table_schema || '.' || ccu.table_name || '.' || ccu.column_name
                                       as references_column
                            from information_schema.table_constraints tc
                            join information_schema.key_column_usage kcu
                              on kcu.constraint_name = tc.constraint_name
                             and kcu.table_schema = tc.table_schema
                            join information_schema.constraint_column_usage ccu
                              on ccu.constraint_name = tc.constraint_name
                            where tc.constraint_type = 'FOREIGN KEY'
                              and tc.table_schema = ? and tc.table_name = ?
                        ) fk on fk.column_name = col.column_name
                        where col.table_schema = ? and col.table_name = ?
                        order by col.ordinal_position
                        """,
                BeanPropertyRowMapper.newInstance(SchemaColumnRes.class),
                schema, tableName, schema, tableName, schema, tableName);
    }

    /**
     * A pooled template for one saved connection. The migration engine (slice 8) reads and writes
     * through this; everything before it only introspects.
     */
    public JdbcTemplate jdbcTemplate(DbConnection connection) {
        return new JdbcTemplate(dataSource(connection));
    }

    public Connection borrow(DbConnection connection) throws SQLException {
        // Console sessions are never pooled: SQL can change role, settings and temporary objects.
        Properties properties = new Properties();
        properties.setProperty("user", connection.getUsername());
        properties.setProperty("password", credentialEncryptionUtil.decrypt(connection.getPasswordEncrypted()));
        properties.setProperty("connectTimeout", "10");
        properties.setProperty("socketTimeout", "35");
        if (connection.isSslEnabled()) properties.setProperty("sslmode", "require");
        Connection jdbc = DriverManager.getConnection(jdbcUrl(connection.getHost(),connection.getPort(),connection.getDatabaseName()), properties);
        jdbc.setSchema(schemaOf(connection));
        return jdbc;
    }

    /**
     * Drops a connection's pool. Must be called whenever the row is edited, disabled or deleted -
     * otherwise a revoked credential keeps working for as long as the pool stays warm.
     */
    public synchronized void evict(Long connectionId) {
        HikariDataSource pool = pools.remove(connectionId);
        if (pool != null) {
            pool.close();
        }
    }

    /** Drops every pool - used when a whole environment or project goes away. */
    public void evictAll() {
        pools.keySet().forEach(this::evict);
    }

    private synchronized DataSource dataSource(DbConnection connection) {
        // Reject excess distinct pools instead of closing a datasource still retained by a run.
        if (!pools.containsKey(connection.getId()) && pools.size() >= 64)
            throw new IllegalStateException("The connection pool limit (64 databases) has been reached. Close unused connections before retrying.");
        return pools.computeIfAbsent(connection.getId(), id -> {
            HikariConfig config = new HikariConfig();
            config.setPoolName("migrator-conn-" + id);
            config.setJdbcUrl(jdbcUrl(connection.getHost(), connection.getPort(), connection.getDatabaseName()));
            config.setUsername(connection.getUsername());
            config.setPassword(credentialEncryptionUtil.decrypt(connection.getPasswordEncrypted()));
            config.setMaximumPoolSize(MAX_POOL_SIZE);
            config.setMinimumIdle(MIN_IDLE);
            config.setIdleTimeout(IDLE_TIMEOUT_MS);
            config.setConnectionTimeout(CONNECTION_TIMEOUT_MS);
            config.setSchema(schemaOf(connection));
            if (connection.isSslEnabled()) {
                config.addDataSourceProperty("ssl", "true");
                config.addDataSourceProperty("sslmode", "require");
            }
            return new HikariDataSource(config);
        });
    }

    private String jdbcUrl(String host, int port, String database) {
        return "jdbc:postgresql://%s:%d/%s".formatted(host, port, database);
    }

    private String schemaOf(DbConnection connection) {
        String schema = connection.getSchemaName();
        return schema == null || schema.isBlank() ? "public" : schema;
    }
}
