package com.migrator.app.core.enums;

/**
 * The events a user can be told about (Project_Requirement.md §21).
 *
 * <p>An enum rather than free-text subjects because the template is what a notification is
 * <em>about</em>, independent of the words used to say it. The stored row keeps this, so a wording
 * change is a change to one switch rather than a rewrite of history — and a future email channel
 * renders the same event differently without a second vocabulary for the same four things.</p>
 *
 * <p>Severity travels with the template rather than being decided at each call site. There is one
 * correct answer per event, and letting the publisher choose is how a failure eventually gets
 * published as INFO by whichever call site was written last.</p>
 */
public enum NotificationTemplateName {

    MIGRATION_STARTED(NotificationSeverity.INFO),

    MIGRATION_COMPLETED(NotificationSeverity.SUCCESS),

    MIGRATION_FAILED(NotificationSeverity.ERROR),

    /**
     * A retry pass finished.
     *
     * <p>WARNING rather than SUCCESS: a retry that resolves nothing is the common case and is not
     * good news, and the one that resolves everything still leaves somebody with a queue to check.
     * The body says which it was; the level says "look at this", which is true either way.</p>
     */
    RETRY_COMPLETED(NotificationSeverity.WARNING);

    private final NotificationSeverity severity;

    NotificationTemplateName(NotificationSeverity severity) {
        this.severity = severity;
    }

    public NotificationSeverity severity() {
        return severity;
    }
}
