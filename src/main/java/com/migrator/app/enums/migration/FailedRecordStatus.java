package com.migrator.app.enums.migration;

/**
 * What has become of a failed record. The engine writes {@link #OPEN}; the rest is slice 9's
 * retry flow, declared here so the column has its full meaning from the first migration rather
 * than gaining values later that older rows silently never used.
 */
public enum FailedRecordStatus {

    /** Recorded and untouched. */
    OPEN("Open"),

    /** A retry is in flight. */
    RETRYING("Retrying"),

    /** A later attempt succeeded. Kept rather than deleted - the history is the point. */
    RESOLVED("Resolved"),

    /** Deliberately abandoned: the row was not supposed to migrate after all. */
    DISCARDED("Discarded");

    private final String label;

    FailedRecordStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
