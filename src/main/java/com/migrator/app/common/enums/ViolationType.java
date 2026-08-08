package com.migrator.app.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum ViolationType {
    UNIQUE_VIOLATION("23505", "Unique Constraint"),
    FOREIGN_KEY_VIOLATION("23503", "Foreign Key Constraint"),
    NOT_NULL_VIOLATION("23502", "Not Null Constraint"),
    VALUE_LENGTH_VIOLATION("22001", "Value too long"),
    VALUE_RANGE_VIOLATION("22003", "Value out of range"),
    DATA_FORMAT("22P02", "Invalid Data format"),
    DATE_FORMAT("22007", "Invalid date/time format"),
    PROPERTY_VALUE_MISSING("", "Value missing"),
    DB_CONNECTION_EXCEPTION("", "DB connection exception"),
    SQL_GRAMMAR_ERROR("", "Syntax error"),
    CONSTRAINT_VIOLATION("", "Constraint violation"),
    DATA_EXCEPTION("", "Data exception"),
    OTHER("", "Other");

    private final String code;
    private final String name;

    public static ViolationType fromCode(String code) {
        for (ViolationType violationType : values()) {
            if (violationType.code.equals(code)) {
                return violationType;
            }
        }
        return OTHER;
    }
}
