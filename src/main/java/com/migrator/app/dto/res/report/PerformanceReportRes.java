package com.migrator.app.dto.res.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PerformanceReportRes {

    private ReportMetaRes meta;

    private Long totalDurationMs;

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
