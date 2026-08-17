package com.migrator.app.enums.profile;

/**
 * Whether a failed validation stops a row or merely notes it (Project_Requirement.md §13).
 *
 * <p>Having both is what makes a dry run useful. A rule can be added as a {@link #WARNING} to find
 * out how much of the data breaks it, then promoted to an {@link #ERROR} once that is known -
 * rather than the alternative, which is discovering the answer by failing ten thousand rows.</p>
 */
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
