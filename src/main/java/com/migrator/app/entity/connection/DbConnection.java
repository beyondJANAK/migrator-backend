package com.migrator.app.entity.connection;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.connection.ConnectionAccessMode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@Entity
@Table(name = "db_connections",
        uniqueConstraints = @UniqueConstraint(name = "uk_connection_environment_code",
                columnNames = {"environment_id", "code"}))
@AllArgsConstructor
@NoArgsConstructor
public class DbConnection extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "db_connection_seq_gen", sequenceName = "db_connection_seq", allocationSize = 1)
    @GeneratedValue(generator = "db_connection_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "environment_id", nullable = false)
    private Long environmentId;

    /** Stable identifier, unique within the environment and immutable after create. */
    @Column(name = "code", nullable = false, length = 60)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "host", nullable = false, length = 255)
    private String host;

    @Column(name = "port", nullable = false)
    @Builder.Default
    private int port = 5432;

    @Column(name = "database_name", nullable = false, length = 128)
    private String databaseName;

    /** Optional; Postgres defaults to {@code public} when unset. */
    @Column(name = "schema_name", length = 128)
    private String schemaName;

    @Column(name = "username", nullable = false, length = 128)
    private String username;

    /** AES-GCM ciphertext. Never logged, never serialized into a response. */
    @Column(name = "password_encrypted", nullable = false, length = 1024)
    private String passwordEncrypted;

    @Column(name = "ssl_enabled", nullable = false)
    @Builder.Default
    private boolean sslEnabled = false;

    @Column(name = "access_mode", nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private ConnectionAccessMode accessMode = ConnectionAccessMode.READ_ONLY;

    @Column(name = "enabled", nullable = false)
    @Builder.Default
    private boolean enabled = true;
}
