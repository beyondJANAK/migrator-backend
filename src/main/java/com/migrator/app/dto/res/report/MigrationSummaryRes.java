package com.migrator.app.dto.res.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/** §18 "Migration Summary" — what the run did, table by table. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class MigrationSummaryRes {

    private ReportMetaRes meta;

    private long totalRows;

    private long processedRows;

    private long successRows;

    private long failedRows;

    private long skippedRows;

    /** Still open in the failed queue — what is left to act on, as against what failed. */
    private long openFailures;

    private Long durationMs;

    private Double rowsPerSecond;

    private List<SummaryTableRes> tables;

    /**
     * Why the run stopped, when it stopped for a reason that was not a row.
     *
     * <p>Kept on the summary rather than only in the failure report: a run that died on a dropped
     * connection has no failed records at all, and a summary that showed zero failures without this
     * line would read as a clean success.</p>
     */
    private String errorMessage;
}
