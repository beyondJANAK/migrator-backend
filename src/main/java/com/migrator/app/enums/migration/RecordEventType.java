package com.migrator.app.enums.migration;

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
