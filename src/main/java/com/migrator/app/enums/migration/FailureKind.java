package com.migrator.app.enums.migration;

public enum FailureKind {

    /** This record itself was rejected. */
    PRIMARY("Failed"),

    /** A record it references failed, so this one could never have been written. */
    DEPENDENCY("Blocked by another record");

    private final String label;

    FailureKind(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
