package com.migrator.app.dto.res.history;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * The whole filtered history in one line (Project_Requirement.md §17).
 *
 * <p>Computed over everything the filters match, not over the page being shown. That is the point of
 * reading it separately: a page describes ten runs, and "we have migrated forty million rows this
 * month, and lost nine hundred of them" describes the thing somebody actually came to find out.</p>
 *
 * <p>It also means the numbers do not move when the user turns a page or types in the search box,
 * which a per-page total would - and a total that changes while you read it is one nobody trusts.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class HistoryStatsRes {

    // --- executions -----------------------------------------------------------------------

    private long runs;

    private long completed;

    private long failed;

    private long cancelled;

    /** Still going, or paused mid-way. Excluded from the averages below for the same reason. */
    private long active;

    // --- tables -----------------------------------------------------------------------------

    /**
     * Table pairings attempted across every run in the set.
     *
     * <p>The level between a run and a row, and the one that is missing everywhere else. A run that
     * says "failed" does not say whether it lost one table or all nine, and the row counts cannot
     * tell you either - nine tables of a thousand rows and one table of nine thousand look identical
     * from there. This is the granularity at which somebody decides whether a migration needs
     * re-running or repairing.</p>
     */
    private long tables;

    private long tablesCompleted;

    private long tablesFailed;

    /** Tables deliberately passed over - a mapping removed from the profile under a paused run. */
    private long tablesSkipped;

    // --- rows -------------------------------------------------------------------------------

    private long successRows;

    private long failedRows;

    private long skippedRows;

    // --- timing -----------------------------------------------------------------------------

    /**
     * Mean duration of the runs that finished, in milliseconds.
     *
     * <p>Finished ones only. An unfinished run has an elapsed time and not a duration, and folding
     * one into an average would make the average drift downward the longer a migration ran.</p>
     */
    private Long averageDurationMs;

    /** The longest finished run in the set - the number capacity planning is actually done on. */
    private Long longestDurationMs;

    /** Rows written per second across every finished run, or null when nothing has finished. */
    private Double rowsPerSecond;
}
