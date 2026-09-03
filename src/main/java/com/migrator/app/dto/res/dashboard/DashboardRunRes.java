package com.migrator.app.dto.res.dashboard;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * A recent migration, for the dashboard's activity list (Project_Requirement.md §19).
 *
 * <p>Narrower than the history row on purpose. History is where a run is looked <em>up</em>, with
 * every connection name and snapshot it carries; this is where one is noticed. The fields here are
 * the ones that decide whether to click: what ran, where, how it ended, and whether it touched
 * production.</p>
 *
 * <p>Anything still running sorts first regardless of when it started - the only rows on this list
 * that can still be acted on.</p>
 */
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
