package com.migrator.app.enums.profile;

import lombok.Getter;

@Getter
public enum SourceKind {

    /** A PostgreSQL connection. Requires {@code source_connection_id}. */
    DATABASE("Database"),

    /** An uploaded workbook. Requires {@code excel_source_id}; each sheet is a source dataset. */
    EXCEL("Excel workbook");

    private final String label;

    SourceKind(String label) {
        this.label = label;
    }

    public boolean isDatabase() {
        return this == DATABASE;
    }
}
