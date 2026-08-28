package com.migrator.app.dto.res.history;

import com.migrator.app.enums.migration.MigrationStatus;
import com.migrator.app.enums.migration.RunTrigger;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * One past migration run (Project_Requirement.md §17).
 *
 * <p>Everything §17 asks to be stored per run - user, project, profile, source, destination, time,
 * duration, status and the three row counts - and every one of them read from the run's own row
 * rather than joined out to the live profile and connections. A run that ran against a connection
 * since deleted still says where it went.</p>
 *
 * <p>The mapping snapshot is deliberately not here. It is by far the largest column in the table and
 * nothing in a history list renders it; the run detail screen fetches it for the one run being
 * opened.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class MigrationHistoryRes {

    private Long id;

    private Long projectId;

    private String projectName;

    private Long profileId;

    private String profileName;

    private int profileVersion;

    // --- where it read from and wrote to, as they were named at the time ---------------------

    private Long sourceConnectionId;

    private String sourceConnectionName;

    private String sourceEnvironmentName;

    private Long destinationConnectionId;

    private String destinationConnectionName;

    private String destinationEnvironmentName;

    private boolean destinationProduction;

    // --- when, and for how long ---------------------------------------------------------------

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;

    /**
     * How long it took, in milliseconds, computed in SQL.
     *
     * <p>Computed rather than stored: it is two columns that are already there, and a stored
     * duration is a third fact that can disagree with them - which it will, the first time a run is
     * resumed or a row is corrected by hand.</p>
     *
     * <p>Null while a run has not finished. A still-running migration has an elapsed time but not a
     * duration, and reporting the first as the second would put an unfinished run into an average.</p>
     */
    private Long durationMs;

    // --- what happened ------------------------------------------------------------------------

    private MigrationStatus status;

    private RunTrigger triggerKind;

    private Long resumedFromRunId;

    private long totalRows;

    private long processedRows;

    private long successRows;

    private long failedRows;

    private long skippedRows;

    /** Open failed records still in this run's queue, so history says what is left to act on. */
    private long openFailures;

    private String errorMessage;

    /** Who started it. Kept even once the account is deactivated - history does not expire. */
    private Long startedById;

    private String startedByName;

    /** Who confirmed a write to production. Null where it was not needed. */
    private String approvedByName;

    private LocalDateTime approvedAt;
}
