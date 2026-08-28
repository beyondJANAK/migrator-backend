package com.migrator.app.enums.report;

/**
 * What reconciliation concluded about one table pairing (platform review §41).
 *
 * <p>Three outcomes and not two, because "could not check" is a real answer and must never be
 * rendered as a pass. A reconciliation that quietly reports success for a table it was unable to
 * count is worse than no reconciliation at all - it is the same output as a genuine match, on the
 * one screen whose entire purpose is to be believed.</p>
 */
public enum ReconcileVerdict {

    /** The destination holds what the run says it wrote, and the checksum agrees where set. */
    MATCHED("Matched"),

    /** The numbers do not agree. Something is missing, duplicated, or altered. */
    MISMATCH("Mismatch"),

    /**
     * The check could not be completed - a table gone, a source unreachable, a column that is not
     * summable. Never a pass, and always carries the reason.
     */
    NOT_VERIFIED("Not verified");

    private final String label;

    ReconcileVerdict(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean isFailure() {
        return this == MISMATCH;
    }
}
