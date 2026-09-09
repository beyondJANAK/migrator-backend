package com.migrator.app.enums.profile;

public enum LookupMissingAction {

    /** Do not migrate this row at all; count it as skipped. */
    SKIP_ROW("Skip the row"),

    /** Record the row as failed, with the unresolved value in the error - the strictest option. */
    FAIL_ROW("Fail the row"),

    /**
     * Insert the missing parent, then use its key. Powerful and the easiest to regret: it writes
     * rows nobody asked for, so it is never the default.
     */
    CREATE_MISSING("Create the missing record"),

    /** Use the rule's own default value as the foreign key. */
    USE_DEFAULT("Use a default value"),

    /** Write null. Only valid when the destination column allows it. */
    LEAVE_NULL("Leave it null");

    private final String label;

    LookupMissingAction(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
