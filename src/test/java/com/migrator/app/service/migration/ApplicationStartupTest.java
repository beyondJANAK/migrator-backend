package com.migrator.app.service.migration;

import io.minio.MinioClient;
import com.migrator.app.service.account.PermissionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import java.sql.DriverManager;
import java.util.UUID;

/** Fresh database startup validates Flyway, Hibernate, bean wiring and bootstrap seeding together. */
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.MOCK)
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named="MIGRATOR_TEST_JDBC_URL",matches=".+")
class ApplicationStartupTest {
    @MockBean MinioClient minio;
    @MockBean PermissionService permissions;
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) throws Exception {
        String original=System.getenv("MIGRATOR_TEST_JDBC_URL");
        String database="startup_"+UUID.randomUUID().toString().replace("-","");
        try(var connection=DriverManager.getConnection(original,"postgres","migrator-test-only");var statement=connection.createStatement()) {
            statement.execute("create database "+database);
        }
        String url=original.substring(0,original.lastIndexOf('/')+1)+database;
        registry.add("spring.datasource.url",()->url);
        registry.add("spring.datasource.username",()->"postgres");
        registry.add("spring.datasource.password",()->"migrator-test-only");
        registry.add("jwt.secret-key",()->java.util.Base64.getEncoder().encodeToString(new byte[32]));
        registry.add("jwt.refresh-key",()->java.util.Base64.getEncoder().encodeToString(new byte[48]));
        registry.add("app.encryption-key",()->java.util.Base64.getEncoder().encodeToString(new byte[32]));
        registry.add("app.cors.allowed-origins",()->"http://localhost:5173");
        registry.add("app.bootstrap-password",()->"test-bootstrap-secret");
        registry.add("minio.access-key",()->"test");
        registry.add("minio.secret-key",()->"test-secret");
    }
    @Test void startsWithValidatedSchemaAndVersionedMigrations() { }
}
