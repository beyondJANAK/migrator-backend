package com.migrator.app.enums.migration;

/**
 * Whether a finding stops a run or merely informs it.
 *
 * <p>Deliberately two values and not three. The question a preflight report has to answer is "can I
 * press go", and every additional level is an invitation to argue about which side of the line
 * something sits on rather than deciding.</p>
 */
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
