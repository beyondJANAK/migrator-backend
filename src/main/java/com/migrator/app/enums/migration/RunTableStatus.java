package com.migrator.app.enums.migration;

/** How far one table pairing got within a run. */
public enum RunTableStatus {

    PENDING("Waiting"),

    RUNNING("Running"),

    COMPLETED("Done"),

    /** Every row failed, or the table could not be read or written at all. */
    FAILED("Failed"),

    /**
     * Passed over without being read. Either the run was cancelled before reaching it, or it was
     * already finished by an earlier attempt of the same run and the checkpoint says so.
     */
    SKIPPED("Skipped");

    private final String label;

    RunTableStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
