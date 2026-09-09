package com.migrator.app.dto.res.report;

import com.migrator.app.enums.migration.MigrationErrorCategory;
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
public class FailureReportRes {

    private ReportMetaRes meta;

    private long totalFailures;

    private long dependencyFailures;

    private long openFailures;

    private long resolvedFailures;

    private long discardedFailures;

    /** One line per category, with counts — the top of the report. */
    private List<CategoryCountRes> byCategory;

    /** One line per destination table, so a failure concentrated in one table is visible as such. */
    private List<TableCountRes> byTable;

    /** The distinct failures themselves, most frequent first, with an example of each. */
    private List<FailureDetailRes> details;

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class CategoryCountRes {

        private MigrationErrorCategory category;

        private long occurrences;

        private double percentage;
    }

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class TableCountRes {

        private String destinationTable;

        private long occurrences;

        private long openOccurrences;
    }

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class FailureDetailRes {

        private MigrationErrorCategory category;

        private String columnName;

        private String message;

        private long occurrences;

        private String destinationTable;

        private String exampleReference;

        private Long exampleRecordId;
    }

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class FailureTotalsRes {

        private long total;

        private long dependencies;

        private long open;

        private long resolved;

        private long discarded;

        private long corrected;

        /** Records that took more than one attempt — a different story from "resolved". */
        private long multipleAttempts;

        private long retryAttempts;
    }
}
