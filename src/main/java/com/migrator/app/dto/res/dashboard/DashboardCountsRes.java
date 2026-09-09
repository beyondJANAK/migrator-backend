package com.migrator.app.dto.res.dashboard;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class DashboardCountsRes {

    /** Projects the caller can reach. For the administrator, every project on the installation. */
    private long projects;

    private Long users;

    /** Every migration run the caller can see, in any state. */
    private long runs;

    /** Running or paused right now - the number somebody checks before starting another. */
    private long running;

    private long failed;

    private long completed;

    private Double successRate;

    /** Rows successfully written across every run the caller can see. */
    private long rowsMigrated;

    /** Failed records still open - the only figure here that is a to-do rather than a fact. */
    private long openFailures;
}
