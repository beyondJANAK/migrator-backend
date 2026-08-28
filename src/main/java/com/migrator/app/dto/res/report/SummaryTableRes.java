package com.migrator.app.dto.res.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** One table pairing's line in the migration summary and the performance report. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class SummaryTableRes {

    private int runOrder;

    private String sourceTable;

    private String destinationTable;

    private String status;

    private long estimatedRows;

    private long processedRows;

    private long successRows;

    private long failedRows;

    private long skippedRows;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;

    /** Null while a table has not finished — an elapsed time is not a duration. */
    private Long durationMs;

    /** Rows written per second for this table. Null where it has no finished duration. */
    private Double rowsPerSecond;

    /**
     * This table's share of the run's total table time, as a percentage.
     *
     * <p>The number the performance report is actually for. "This table took four minutes" is not
     * useful on its own; "this table was 80% of the run" tells you where to look.</p>
     */
    private Double shareOfTimePercent;

    private String errorMessage;
}
