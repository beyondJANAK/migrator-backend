package com.migrator.app.core.enums;

public enum NotificationTemplateName {

    MIGRATION_STARTED(NotificationSeverity.INFO),

    MIGRATION_COMPLETED(NotificationSeverity.SUCCESS),

    MIGRATION_FAILED(NotificationSeverity.ERROR),

    RETRY_COMPLETED(NotificationSeverity.WARNING);

    private final NotificationSeverity severity;

    NotificationTemplateName(NotificationSeverity severity) {
        this.severity = severity;
    }

    public NotificationSeverity severity() {
        return severity;
    }
}
