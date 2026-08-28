package com.migrator.app.enums.migration;

/** What started a run. Slices 9 and 14 add to this; recorded from the first run so history reads. */
public enum RunTrigger {

    /** Someone pressed the button. */
    MANUAL("Started manually"),

    /** Continuation of a paused run, which is a new pass over the same checkpoint. */
    RESUME("Resumed"),

    /** Slice 9 - re-running failed records rather than the whole profile. */
    RETRY("Retry of failed records");

    private final String label;

    RunTrigger(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
