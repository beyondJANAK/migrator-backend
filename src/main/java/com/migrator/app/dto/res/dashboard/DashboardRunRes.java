package com.migrator.app.dto.res.dashboard;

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
public class DashboardRunRes {

    private Long id;

    private Long projectId;

    private String projectName;

    private Long profileId;

    private String profileName;

    private String status;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;

    /** Null while the run is still going: elapsed time is not a duration. */
    private Long durationMs;

    private long totalRows;

    private long processedRows;

    private long successRows;

    private long failedRows;

    /** Whether the destination environment is marked production - the flag worth a colour. */
    private boolean destinationProduction;

    private String startedByName;
}
