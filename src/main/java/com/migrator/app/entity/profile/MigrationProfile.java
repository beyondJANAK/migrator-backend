package com.migrator.app.entity.profile;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.profile.KeyStrategy;
import com.migrator.app.enums.profile.ProfileStatus;
import com.migrator.app.enums.profile.SourceKind;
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
@Table(name = "migration_profiles",
        uniqueConstraints = @UniqueConstraint(name = "uk_profile_project_code",
                columnNames = {"project_id", "code"}))
@AllArgsConstructor
@NoArgsConstructor
public class MigrationProfile extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "migration_profile_seq_gen", sequenceName = "migration_profile_seq", allocationSize = 1)
    @GeneratedValue(generator = "migration_profile_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** Stable identifier, unique within the project and immutable after create. */
    @Column(name = "code", nullable = false, length = 60)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    /** The database rows are read from. */

    @Column(name = "source_kind", nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private SourceKind sourceKind = SourceKind.DATABASE;

    @Column(name = "source_connection_id")
    private Long sourceConnectionId;

    /** Required when {@link #sourceKind} is {@code EXCEL}, and null otherwise. */
    @Column(name = "excel_source_id")
    private Long excelSourceId;

    /** The database rows are written to. May be the same one - copying between schemas is valid. */
    @Column(name = "destination_connection_id", nullable = false)
    private Long destinationConnectionId;

    @Column(name = "status", nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private ProfileStatus status = ProfileStatus.DRAFT;

    /** Bumped on every structural change, so a recorded run can name the shape it ran. */
    @Column(name = "version", nullable = false)
    @Builder.Default
    private int version = 1;

    @Column(name = "key_strategy", nullable = false, length = 30)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private KeyStrategy keyStrategy = KeyStrategy.DESTINATION_GENERATED;

    /** A production destination forces approval regardless; this adds it to other profiles. */
    @Column(name = "approval_required", nullable = false)
    @Builder.Default
    private boolean approvalRequired = false;

    @Column(name = "batch_size", nullable = false)
    @Builder.Default
    private int batchSize = 1000;

    @Column(name = "max_retries", nullable = false)
    @Builder.Default
    private int maxRetries = 0;

    @Column(name = "retry_delay_seconds", nullable = false)
    @Builder.Default
    private int retryDelaySeconds = 5;
}
