package com.migrator.app.enums.migration;

/**
 * Why a record failed (platform review §14).
 *
 * <p>The distinction exists because it changes what a person has to do. A record that failed on its
 * own merits needs looking at. A record that failed only because the row it depends on failed needs
 * nothing - fixing the parent fixes it, and retrying the parent re-queues it automatically. Making
 * someone retry a thousand orders by hand because one customer had a bad email address is the
 * failure mode this prevents.</p>
 */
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
