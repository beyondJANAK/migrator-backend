package com.migrator.app.dto.res.migration;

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

    private Long createdBy;
    private LocalDateTime createdDate;
    private String approvedByName;
    private Long rejectedBy;
    private String rejectedByName;
    private LocalDateTime rejectedAt;
    private String rejectionReason;
    private String sourceConnectionName;
    private String destinationConnectionName;
    private String destinationEnvironmentName;

    private Long approvedBy;

    private LocalDateTime approvedAt;

    private LocalDateTime rolledBackAt;

    private String rolledBackByName;

    private Long rolledBackRows;

    private String errorMessage;

    /** Who started it, resolved for display. */
    private String startedByName;

}
