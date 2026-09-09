package com.migrator.app.enums.migration;

public enum IssueSeverity {

    /** The run cannot start, or these rows cannot succeed. Something has to change first. */
    BLOCKER("Blocker"),

    /** Worth reading before pressing go; the run will proceed. */
    WARNING("Warning");

    private final String label;

    IssueSeverity(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean isBlocker() {
        return this == BLOCKER;
    }
}
