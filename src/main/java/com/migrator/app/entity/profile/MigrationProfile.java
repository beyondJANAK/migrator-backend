package com.migrator.app.entity.profile;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.profile.KeyStrategy;
import com.migrator.app.enums.profile.SourceKind;
import com.migrator.app.enums.profile.ProfileStatus;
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

/**
 * A reusable migration configuration (Project_Requirement.md §5, §24) - which database feeds which,
 * which tables and columns line up, and how the run should be paced.
 *
 * <p>A profile names <b>connections</b>, and connections belong to environments, so a profile is
 * inherently tied to the pair of environments it was built against. Reusing one across
 * environments (§24) is therefore a duplicate-and-repoint, not a hidden late binding: the
 * destination schema in QA and in Production are supposed to match, but a profile that silently
 * followed whichever environment the user happened to be in would make "run this against
 * Production" a guess rather than a decision.</p>
 *
 * <p>{@link #version} counts structural changes - it is bumped whenever mappings are saved, so a
 * run recorded later can say which shape of the profile it used. The mappings themselves live in
 * {@link ProfileTableMapping} and {@link ProfileColumnMapping} rather than in a serialized blob,
 * because the engine, the dry run and the reports all need to query them.</p>
 */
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
    /**
     * What this profile reads from (platform review §8).
     *
     * <p>Defaults to {@code DATABASE}, which is what every profile written before slice 11 is, and
     * what the migration script backfills them to. The two columns below are conditionally required
     * on it - and that condition is enforced in {@code ProfileService}, not by the schema, because a
     * check constraint spanning two nullable columns is the kind of thing that blocks a later source
     * kind for no benefit.</p>
     */
    @Column(name = "source_kind", nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private SourceKind sourceKind = SourceKind.DATABASE;

    /**
     * Required when {@link #sourceKind} is {@code DATABASE}, and null otherwise.
     *
     * <p>Nullable as of slice 11. It was {@code NOT NULL}, which built "the source is a PostgreSQL
     * database" into the profile table itself and left Excel import with a choice between a parallel
     * profile table and a column the schema calls mandatory that the code quietly treats as
     * optional. The review called that out as the one architectural point contradicting already-built
     * schema; this is the correction.</p>
     */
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

    /**
     * The default answer to "where does the destination's primary key come from" (RELATIONSHIPS §7)
     * for every table mapping that does not override it.
     *
     * <p>A default rather than the setting itself, because a single run routinely preserves ids for
     * small reference tables and lets the destination generate them for the large ones. Stating it
     * once here is what keeps the per-table field empty on the tables where it does not matter.</p>
     */
    @Column(name = "key_strategy", nullable = false, length = 30)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private KeyStrategy keyStrategy = KeyStrategy.DESTINATION_GENERATED;

    /** Rows per insert batch (§5 "Batch size"); the engine reads and writes in these steps. */
    @Column(name = "batch_size", nullable = false)
    @Builder.Default
    private int batchSize = 1000;

    /** §5 "Retry settings" - how many times a failed batch is retried before it is recorded failed. */
    @Column(name = "max_retries", nullable = false)
    @Builder.Default
    private int maxRetries = 0;

    @Column(name = "retry_delay_seconds", nullable = false)
    @Builder.Default
    private int retryDelaySeconds = 5;
}
