package com.migrator.app.common.enums;

/** Grows as later slices need it (req §21: migration started/completed/failed/retry-completed). */
public enum NotificationTemplateName {
    MIGRATION_STARTED,
    MIGRATION_COMPLETED,
    MIGRATION_FAILED,
    RETRY_COMPLETED
}
