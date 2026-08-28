package com.migrator.app.dto.res.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * §18 "Performance Report" — how fast, per table, and where the time actually went.
 *
 * <p>Written to answer one question: how long will the next run take, and what should be changed
 * before it. So the headline is not the total — that is on the summary — but the distribution: a
 * run where one table is 80% of the time is a completely different planning problem from one where
 * twelve tables are even, and the two are indistinguishable from a total.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PerformanceReportRes {

    private ReportMetaRes meta;

    private Long totalDurationMs;

    /**
     * Time inside the table loops, added up.
     *
     * <p>Reported next to the wall-clock total on purpose. The gap between them is preflight,
     * introspection, the deferred second pass and the settling — and when that gap is large, tuning
     * the batch size will not help, which is the wrong conclusion a table-only view invites.</p>
     */
    private Long tableTimeMs;

    private long successRows;

    private Double rowsPerSecond;

    /** The profile's batch size for this run — the first thing anybody changes. */
    private int batchSize;

    /** Tables slowest first, which is the order they should be read in. */
    private List<SummaryTableRes> tables;

    /** The single largest consumer of time, named so the report has a conclusion. */
    private String slowestTable;

    private Double slowestTableSharePercent;
}
