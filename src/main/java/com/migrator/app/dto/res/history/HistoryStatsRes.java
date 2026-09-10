package com.migrator.app.dto.res.history;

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
public class HistoryStatsRes {

    private long runs;

    private long completed;

    private long failed;

    private long cancelled;

    private long rejected;

    /** Still going, or paused mid-way. Excluded from the averages below for the same reason. */
    private long active;

    private long tables;

    private long tablesCompleted;

    private long tablesFailed;

    /** Tables deliberately passed over - a mapping removed from the profile under a paused run. */
    private long tablesSkipped;

    private long successRows;

    private long failedRows;

    private long skippedRows;

    private Long averageDurationMs;

    /** The longest finished run in the set - the number capacity planning is actually done on. */
    private Long longestDurationMs;

    /** Rows written per second across every finished run, or null when nothing has finished. */
    private Double rowsPerSecond;
}
