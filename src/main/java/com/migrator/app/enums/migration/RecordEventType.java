package com.migrator.app.enums.migration;

/**
 * What happened to a failed record, one row per event (Project_Requirement.md §16).
 *
 * <p>The history is append-only and it is the point of the feature. A failed-record queue that only
 * shows the current state cannot answer the question people actually ask months later - "who
 * changed this value, and did it work?" - and on a migration that is precisely the question, because
 * the source system it came from is usually switched off by then.</p>
 *
 * <p>There is deliberately no {@code CAPTURED} event. The engine writes failures in batches of
 * thousands and a history row per capture would double the largest table in the schema to record
 * something the record itself already says. The history begins when a person first touches it.</p>
 */
public enum RecordEventType {

    /** Someone edited the payload. The event carries what they changed it to. */
    CORRECTED("Corrected"),

    /** Someone uploaded corrections in bulk from a spreadsheet. */
    IMPORTED("Imported from file"),

    /** A retry was attempted and failed again. The event carries the new error. */
    RETRIED("Retried"),

    /** A retry succeeded. The event carries the destination key that was written. */
    RESOLVED("Resolved"),

    /** Deliberately abandoned - the row was not supposed to migrate after all. */
    DISCARDED("Discarded"),

    /** A discarded record brought back into the queue. */
    REOPENED("Reopened");

    private final String label;

    RecordEventType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
