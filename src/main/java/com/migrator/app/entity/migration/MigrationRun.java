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

import java.time.LocalDateTime;

/**
 * One execution of a migration profile (Project_Requirement.md §15, §17).
 *
 * <p>This row is the run. Not a handle on a thread - the thread is an implementation detail that
 * does not survive a restart, and a run has to. Pause writes a status and a checkpoint; resume
 * starts a fresh orchestrator that reads them. That is what makes "pause, deploy, resume" work,
 * and it falls out of keeping the state here rather than in memory.</p>
 *
 * <p>{@link #mappingSnapshot} is the platform review's §33 decision: the resolved mapping as it was
 * at start, stored whole. A version number alone cannot explain a run years later, and
 * reconstructing one from a chain of edits is exactly the kind of thing that turns out to be
 * impossible on the day it matters.</p>
 */
@Getter
@Setter
@Builder
@org.hibernate.annotations.DynamicUpdate
@Entity
@Table(name = "migration_runs")
@AllArgsConstructor
@NoArgsConstructor
public class MigrationRun extends AuditActiveEntity {

    @Column(name = "execution_id", length = 36)
    private String executionId;

    @Version
    @Column(name = "lock_version", nullable = false, columnDefinition = "bigint default 0")
    private long lockVersion;

    @Id
    @SequenceGenerator(name = "migration_run_seq_gen", sequenceName = "migration_run_seq", allocationSize = 1)
    @GeneratedValue(generator = "migration_run_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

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

    // --- counts, updated after every batch ------------------------------------------------------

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

    // --- §23 environment protection --------------------------------------------------------------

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

    // --- slice 16, rollback -----------------------------------------------------------------------

    /**
     * When this run was undone, if it was.
     *
     * <p>Three columns rather than a {@code ROLLED_BACK} status, because they are two different
     * facts and collapsing them loses one. The run still completed - that happened, and History is
     * right to keep saying so. That it was later undone is a second event with its own actor and its
     * own time, and overwriting the status would erase whether the rollback followed a success or a
     * failure, which is the first thing anybody asks.</p>
     */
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

    // --- §17 where the data came from and went, as it was at the time -------------------------

    /**
     * The two ends of the migration, denormalised onto the run.
     *
     * <p>§17 asks history to record the source and the destination, and the ids alone cannot do it.
     * A profile can be repointed at a different connection tomorrow, a connection can be renamed or
     * deleted, and an environment can be reclassified - after any of which a history that joined out
     * to them would quietly start describing somewhere the data never went. That is worse than no
     * answer, because it is a confident wrong one, and "where did this actually go" is the question
     * a migration has to answer years later.</p>
     *
     * <p>The same reasoning already applies to {@code profileName} and {@code destinationProduction}
     * above; this extends it to the rest of what §17 asks for. The ids are kept alongside the names
     * so a run can still link to a connection that is <em>not</em> gone.</p>
     */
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
