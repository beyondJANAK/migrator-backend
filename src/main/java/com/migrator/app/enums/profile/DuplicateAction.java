package com.migrator.app.enums.profile;

/**
 * What an insert does when the destination already holds a row with the same key
 * (Project_Requirement.md §10 "Duplicate detection").
 *
 * <p>Only meaningful for the insert modes: {@code UPSERT} answers this question by definition, and
 * {@code UPDATE} never inserts. The default is {@link #FAIL} because a duplicate is usually a sign
 * that the migration has already run, and discovering that halfway through is far better than
 * silently skipping half the rows and reporting success.</p>
 */
public enum DuplicateAction {

    /** Record the row as failed and carry on with the rest of the batch. */
    FAIL("Fail the row"),

    /** Leave the existing row alone and count the source row as skipped, not failed. */
    SKIP("Skip the row");

    private final String label;

    DuplicateAction(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
