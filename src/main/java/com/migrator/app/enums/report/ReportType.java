package com.migrator.app.enums.report;

import lombok.Getter;

@Getter
public enum ReportType {

    MIGRATION_SUMMARY("Migration summary"),

    FAILURE("Failure report"),

    PERFORMANCE("Performance report"),

    RETRY("Retry report"),

    RECONCILIATION("Reconciliation");

    private final String label;

    ReportType(String label) {
        this.label = label;
    }

}
