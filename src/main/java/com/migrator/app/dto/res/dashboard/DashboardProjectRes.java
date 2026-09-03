package com.migrator.app.dto.res.dashboard;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * One project's recent activity, for the dashboard's project table (Project_Requirement.md §19).
 *
 * <p>Ordered by what has been happening rather than alphabetically, and windowed rather than
 * all-time. The question this answers is "where should I be looking today", and a project that has
 * not run anything in a month is not the answer to it however much it migrated last year.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class DashboardProjectRes {

    private Long id;

    private String name;

    /** Runs started inside the window. */
    private long runs;

    private long failedRuns;

    private long rowsMigrated;

    /**
     * Failed records still open in this project.
     *
     * <p>Not windowed, unlike everything else on this row. An open failure from three weeks ago is
     * still open, and a count that aged out of the window would quietly report it as dealt with.</p>
     */
    private long openFailures;

    private LocalDateTime lastRunAt;

    /** The status of that last run, so a red project is visible without opening it. */
    private String lastRunStatus;
}
