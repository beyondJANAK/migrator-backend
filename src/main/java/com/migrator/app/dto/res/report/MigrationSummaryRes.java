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

    private String errorMessage;
}
