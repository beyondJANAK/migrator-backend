package com.migrator.app.dto.res.migration;

import com.migrator.app.enums.migration.MigrationStatus;
import com.migrator.app.enums.migration.RunTrigger;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

/** One migration run (Project_Requirement.md §15, §17). */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class MigrationRunRes {

    private Long id;

    private Long projectId;

    private Long profileId;

    private String profileName;

    private int profileVersion;

    private MigrationStatus status;

    private RunTrigger triggerKind;

    private Long resumedFromRunId;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;

    private long totalRows;

    private long processedRows;

    private long successRows;

    private long failedRows;

    private long skippedRows;

    private String currentTable;

    private boolean destinationProduction;

    private Long approvedBy;

    private LocalDateTime approvedAt;

    /**
     * When this run was undone, if it was (slice 16).
     *
     * <p>Beside the status rather than replacing it. The run still completed — that happened, and
     * the screen is right to keep saying so; that it was later undone is a second fact with its own
     * time and its own actor. It is also what stops the screen offering a rollback twice.</p>
     */
    private LocalDateTime rolledBackAt;

    private String rolledBackByName;

    private Long rolledBackRows;

    private String errorMessage;

    /** Who started it, resolved for display. */
    private String startedByName;

    /** Present on the detail read, absent from the list - a run has as many as the profile has. */
    private List<RunTableRes> tables;

    /** What went wrong, grouped by kind with counts. Absent from the list. */
    private List<RunFailureSummaryRes> failureSummary;
}
