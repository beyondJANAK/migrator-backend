package com.migrator.app.service.migration;

import com.migrator.app.enums.migration.MigrationErrorCategory;
import lombok.Getter;

@Getter
public class RowValueException extends RuntimeException {

    private final MigrationErrorCategory category;

    /** The value that caused it, as text, for the one example the report shows. Nullable. */
    private final transient Object offendingValue;

    private final String errorCode;

    public RowValueException(MigrationErrorCategory category, String message, Object offendingValue) {
        this(category, message, offendingValue, null);
    }

    public RowValueException(MigrationErrorCategory category, String message, Object offendingValue,
                             String errorCode) {
        super(message, null, false, false);
        this.category = category;
        this.offendingValue = offendingValue;
        this.errorCode = errorCode;
    }

    public RowValueException(MigrationErrorCategory category, String message) {
        this(category, message, null, null);
    }
}
