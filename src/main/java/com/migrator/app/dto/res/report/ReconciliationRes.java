package com.migrator.app.dto.res.report;

import com.migrator.app.enums.report.ReconcileVerdict;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;

/**
 * Post-migration verification (platform review §41).
 *
 * <p>The only report that goes and looks. The other four report what the engine believes happened,
 * from this platform's own counters; this one counts the source and the destination and compares
 * them. The review's sentence is the justification and is worth keeping verbatim: <i>"a run that
 * reports success without reconciling has only proved that no statement raised an error."</i></p>
 *
 * <h3>What each number is worth</h3>
 * <p>The three counts are deliberately kept apart rather than reduced to one verdict number,
 * because they prove different things and two of them are routinely misread:</p>
 * <ul>
 *   <li>{@code sourceRows} — what was there to migrate. Counted, not estimated.</li>
 *   <li>{@code writtenByRun} — rows <b>this run</b> created, from the identity map. The trustworthy
 *       number, and the only one that isolates this run from everything else in the table.</li>
 *   <li>{@code destinationRows} — everything in the destination table. Context, not evidence: on a
 *       table that already held data, or that two runs have written to, this legitimately exceeds
 *       what the run wrote and a report treating that as a fault would cry wolf.</li>
 * </ul>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ReconciliationRes {

    private ReportMetaRes meta;

    /** The headline: does the whole run reconcile. False if any table mismatched. */
    private boolean reconciled;

    private int tablesChecked;

    private int tablesMatched;

    private int tablesMismatched;

    private int tablesNotVerified;

    private List<TableReconcileRes> tables;

    /**
     * One table pairing, counted on both sides.
     */
    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class TableReconcileRes {

        private String sourceTable;

        private String destinationTable;

        private String logicalEntity;

        private ReconcileVerdict verdict;

        /** Rows in the source dataset now. Counted, not the planner's estimate. */
        private Long sourceRows;

        /** Rows this run wrote, from the identity map. The number that isolates this run. */
        private Long writtenByRun;

        /** Everything in the destination table. Context — it may legitimately exceed the above. */
        private Long destinationRows;

        private long failedRows;

        private long skippedRows;

        /**
         * What the run's own arithmetic says should have been written: source − failed − skipped.
         *
         * <p>Compared against {@code writtenByRun} rather than against the destination total, which
         * is what makes the check meaningful on a table that already had rows in it.</p>
         */
        private Long expectedRows;

        /** {@code writtenByRun − expectedRows}. Zero on a match; signed, so the direction shows. */
        private Long rowDelta;

        // --- the checksum, where one is configured -------------------------------------------

        private String checksumColumn;

        private BigDecimal sourceChecksum;

        private BigDecimal destinationChecksum;

        /**
         * Why this table could not be verified, or why it mismatched, in words.
         *
         * <p>Always populated for anything that is not a clean match. A verdict with no explanation
         * is one somebody has to reproduce by hand to act on.</p>
         */
        private String detail;
    }
}
