package com.migrator.app.entity.migration;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.migration.MigrationStatus;
import com.migrator.app.enums.migration.RunTrigger;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.DynamicUpdate;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@DynamicUpdate
@Entity
@Table(name = "migration_runs")
@AllArgsConstructor
@NoArgsConstructor
public class MigrationRun extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "migration_run_seq_gen", sequenceName = "migration_run_seq", allocationSize = 1)
    @GeneratedValue(generator = "migration_run_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "execution_id", length = 36)
    private String executionId;

    @Version
    @Column(name = "lock_version", nullable = false, columnDefinition = "bigint default 0")
    private long lockVersion;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    /** Denormalized so history reads without joining a profile that may since have been renamed. */
    @Column(name = "profile_name", nullable = false, length = 100)
    private String profileName;

    /** The profile's version at start - what {@link #mappingSnapshot} is a copy of. */
    @Column(name = "profile_version", nullable = false)
    private int profileVersion;

    /**
     * The whole resolved mapping at start, as JSON. Large, and worth it: without it a completed run
     * can say which profile it used but not what that profile said, which is the only question
     * anybody asks about a migration after the fact.
     */
    @Column(name = "mapping_snapshot", columnDefinition = "text")
    private String mappingSnapshot;

    @Column(name = "status", nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private MigrationStatus status = MigrationStatus.PENDING;

    @Column(name = "trigger_kind", nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private RunTrigger triggerKind = RunTrigger.MANUAL;

    /** The run this one continues, for a resume. Null for a first attempt. */
    @Column(name = "resumed_from_run_id")
    private Long resumedFromRunId;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    /** Every included table's estimated size added up, for the progress bar's denominator. */
    @Column(name = "total_rows", nullable = false)
    @Builder.Default
    private long totalRows = 0;

    @Column(name = "processed_rows", nullable = false)
    @Builder.Default
    private long processedRows = 0;

    @Column(name = "success_rows", nullable = false)
    @Builder.Default
    private long successRows = 0;

    @Column(name = "failed_rows", nullable = false)
    @Builder.Default
    private long failedRows = 0;

    /** Rows a rule said not to migrate - not failures, and counted apart so they do not look like it. */
    @Column(name = "skipped_rows", nullable = false)
    @Builder.Default
    private long skippedRows = 0;

    /** What the run is on right now, for the live status line. */
    @Column(name = "current_table", length = 256)
    private String currentTable;

    /**
     * True when the destination environment is marked production. Recorded on the run rather than
     * read from the environment later: whether this run needed confirmation is a fact about the run,
     * and an environment reclassified afterwards must not rewrite its own history.
     */
    @Column(name = "destination_production", nullable = false)
    @Builder.Default
    private boolean destinationProduction = false;

    /** Who confirmed a write to production, and when. Null when it was not needed. */
    @Column(name = "approved_by")
    private Long approvedBy;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "rejected_by")
    private Long rejectedBy;

    @Column(name = "rejected_at")
    private LocalDateTime rejectedAt;

    @Column(name = "rejection_reason", length = 1000)
    private String rejectionReason;

    @Column(name = "rolled_back_at")
    private LocalDateTime rolledBackAt;

    @Column(name = "rolled_back_by")
    private Long rolledBackBy;

    /** How many rows were removed. Kept because the identity map it was counted from is gone after. */
    @Column(name = "rolled_back_rows")
    private Long rolledBackRows;

    /** Why the run stopped, when it stopped for a reason that was not a row. */
    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;

    @Column(name = "source_connection_id")
    private Long sourceConnectionId;

    @Column(name = "source_connection_name", length = 100)
    private String sourceConnectionName;

    @Column(name = "source_environment_name", length = 100)
    private String sourceEnvironmentName;

    @Column(name = "destination_connection_id")
    private Long destinationConnectionId;

    @Column(name = "destination_connection_name", length = 100)
    private String destinationConnectionName;

    @Column(name = "destination_environment_name", length = 100)
    private String destinationEnvironmentName;
}
