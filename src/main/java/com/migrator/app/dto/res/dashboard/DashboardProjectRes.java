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
public class DashboardProjectRes {

    private Long id;

    private String name;

    /** Runs started inside the window. */
    private long runs;

    private long failedRuns;

    private long rowsMigrated;

    private long openFailures;

    private LocalDateTime lastRunAt;

    /** The status of that last run, so a red project is visible without opening it. */
    private String lastRunStatus;
}
