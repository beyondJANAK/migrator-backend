package com.migrator.app.enums.profile;

public enum RuleSeverity {

    /** The row does not migrate; it is recorded as a failed record with this rule's message. */
    ERROR("Error"),

    /** The row migrates; the breach is counted and reported. */
    WARNING("Warning");

    private final String label;

    RuleSeverity(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
