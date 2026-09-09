package com.migrator.app.dto.res.report;

import com.migrator.app.enums.report.ReconcileVerdict;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;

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

        private Long expectedRows;

        /** {@code writtenByRun − expectedRows}. Zero on a match; signed, so the direction shows. */
        private Long rowDelta;

        private String checksumColumn;

        private BigDecimal sourceChecksum;

        private BigDecimal destinationChecksum;

        private String detail;
    }
}
