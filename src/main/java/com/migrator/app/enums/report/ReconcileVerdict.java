package com.migrator.app.enums.report;

import lombok.Getter;

@Getter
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

    public boolean isFailure() {
        return this == MISMATCH;
    }
}
