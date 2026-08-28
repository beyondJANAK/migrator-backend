package com.migrator.app.dto.res.report;

import com.migrator.app.enums.migration.MigrationErrorCategory;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * §18 "Failure Report" — what failed, grouped by category rather than by message.
 *
 * <p>The grouping is the whole value. A run that failed four thousand records failed them in a
 * handful of ways, and the ways are what somebody acts on; four thousand error strings is a list
 * nobody reads. The platform review's §27 is the same point: "failed grouped by category is
 * actionable and grouped by message is not".</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class FailureReportRes {

    private ReportMetaRes meta;

    private long totalFailures;

    /**
     * Of those, how many failed only because something they reference failed.
     *
     * <p>Reported first because it changes what the reader does. A failure report that is mostly
     * dependencies describes a handful of broken parent rows, not thousands of broken children.</p>
     */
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

        /**
         * Share of this run's failures, computed in SQL by a window function.
         *
         * <p>No display label beside it: the frontend already owns the category names, and sending
         * a second copy from here would be two places for them to disagree.</p>
         */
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

    /**
     * One distinct failure, its count, and one real record that hit it.
     *
     * <p>Flat rather than wrapping a {@code RunFailureSummaryRes}. Nesting a DTO to reuse four
     * fields bought nothing and cost the thing that matters here: MyBatis maps a flat row straight
     * into this, so the query returns the report's own type and no code unpacks it by hand.</p>
     */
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

        /**
         * The source key of one record that hit this, so a reader can go and look at it.
         *
         * <p>One example rather than all of them: the point of the report is the pattern, and the
         * individual records are a click away on the failed-records screen.</p>
         */
        private String exampleReference;

        private Long exampleRecordId;
    }

    /**
     * The queue's totals, as one row.
     *
     * <p>Its own type so the counting query maps into something rather than into a {@code Map} the
     * service has to know the keys of. Shared with the retry report, which asks the same question
     * of the same table.</p>
     */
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
