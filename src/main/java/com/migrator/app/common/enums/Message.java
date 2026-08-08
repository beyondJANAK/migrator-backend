package com.migrator.app.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Message codes resolved through CustomMessageSource + messages.properties.
 * Trimmed to what Slice 0 (foundation + auth) needs; grow this enum as new
 * features are added rather than hardcoding strings (BACKEND_PROJECT_PATTERN.md §5).
 */
@Getter
@AllArgsConstructor
public enum Message {
    SUCCESS("request.success"),
    INVALID("request.invalid"),
    INTERNAL_SERVER_ERROR("internal.server.error"),
    UNAUTHORIZED("request.unauthorized"),
    RESOURCE_ALREADY_EXISTS("resource.already.exists"),
    NOT_FOUND("not.found"),
    ACCESS_DENIED("access.denied"),
    REQUIRED("required"),
    UNIQUE_VIOLATION("violation.unique"),
    FOREIGN_KEY_VIOLATION("violation.fk"),
    NOT_NULL_VIOLATION("violation.not.null"),
    LENGTH_VIOLATION("violation.length"),
    RANGE_VIOLATION("violation.range"),
    DATA_FORMAT_VIOLATION("violation.data.format"),
    DATE_TIME_FORMAT_VIOLATION("violation.date.format"),
    CONSTRAINT_VIOLATION("violation.constraint"),
    DATA_EXCEPTION("data.exception"),
    PROPERTY_EXCEPTION("property.value.exception"),
    EXPIRED("expired"),
    DELETED("deleted"),
    SAVE("saved.success"),
    UPDATE("update.success"),
    INVALID_CREDENTIALS("invalid.credentials");

    final String code;
}
