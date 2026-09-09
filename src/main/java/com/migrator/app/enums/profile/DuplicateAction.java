package com.migrator.app.enums.profile;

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
