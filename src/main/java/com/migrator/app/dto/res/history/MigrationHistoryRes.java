package com.migrator.app.dto.res.history;

import com.migrator.app.enums.migration.MigrationStatus;
import com.migrator.app.enums.migration.RunTrigger;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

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

    private Long sourceConnectionId;

    private String sourceConnectionName;

    private String sourceEnvironmentName;

    private Long destinationConnectionId;

    private String destinationConnectionName;

    private String destinationEnvironmentName;

    private boolean destinationProduction;

    private LocalDateTime requestedAt;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;

    private Long durationMs;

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
