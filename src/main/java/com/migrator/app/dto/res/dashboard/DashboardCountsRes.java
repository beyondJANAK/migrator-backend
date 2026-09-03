package com.migrator.app.dto.res.dashboard;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * The headline figures (Project_Requirement.md §19).
 *
 * <p><b>All-time, deliberately.</b> These are the "how big is this installation" numbers - how many
 * projects exist, how much has ever been migrated - and a window would make them answer a different
 * question than the one the labels ask. The recent shape is {@link DashboardTrendPointRes}'s job,
 * and the two are on the same screen precisely so neither has to be both.</p>
 *
 * <p>Every count is scoped to what the caller may reach, in the SQL. A dashboard that totalled
 * projects the reader cannot open would disclose in aggregate exactly what the project list refuses
 * to disclose row by row.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class DashboardCountsRes {

    /** Projects the caller can reach. For the administrator, every project on the installation. */
    private long projects;

    /**
     * Active user accounts, or null when the caller may not see the Users screen.
     *
     * <p>Null rather than zero, and the card drops the tile rather than showing "0 users" - which
     * would be a false statement rather than a hidden one. The number belongs to the Users screen,
     * so it follows that screen's permission rather than being visible to anybody who can reach a
     * dashboard.</p>
     */
    private Long users;

    /** Every migration run the caller can see, in any state. */
    private long runs;

    /** Running or paused right now - the number somebody checks before starting another. */
    private long running;

    private long failed;

    private long completed;

    /**
     * Completed as a percentage of finished runs, or null when nothing has finished yet.
     *
     * <p>Over <em>finished</em> runs only. Counting a run that is still going as "not yet a success"
     * would make the rate dip every time somebody starts a migration and recover when it lands,
     * which is movement that means nothing. Null rather than 100 or 0 on an empty installation: a
     * success rate over no runs is not a number, and inventing one makes a new install look either
     * perfect or broken.</p>
     */
    private Double successRate;

    /** Rows successfully written across every run the caller can see. */
    private long rowsMigrated;

    /** Failed records still open - the only figure here that is a to-do rather than a fact. */
    private long openFailures;
}
