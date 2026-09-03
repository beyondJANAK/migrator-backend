package com.migrator.app.core.enums;

/**
 * How loudly a notification should present itself.
 *
 * <p>Four levels rather than a boolean, because "a migration finished" and "a migration failed" are
 * both things the user asked to be told about and only one of them is a problem. A bell that renders
 * every item identically makes the reader do that sorting themselves, every time, on the one
 * surface designed to be read at a glance.</p>
 *
 * <p>Not the same thing as {@link Message} or an HTTP status: this describes the <em>event</em>, not
 * the request that observed it. A failed migration reported successfully is a SUCCESS response
 * carrying an ERROR notification.</p>
 */
public enum NotificationSeverity {
    INFO,
    SUCCESS,
    WARNING,
    ERROR
}
