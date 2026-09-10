package com.migrator.app.enums.profile;

import lombok.Getter;

@Getter
public enum TransformationType {

    /** Remove leading and trailing whitespace. No arguments. */
    TRIM("Trim", 0),

    UPPERCASE("Uppercase", 0),

    LOWERCASE("Lowercase", 0),

    /** Title-case each word - names and city fields, mostly. No arguments. */
    TITLE_CASE("Title case", 0),

    /** {@code pattern} = the text to find, {@code replacement} = what to put in its place. */
    REPLACE("Replace text", 2),

    /** The same, but {@code pattern} is a regular expression. */
    REGEX_REPLACE("Replace by pattern", 2),

    /** {@code pattern} = the text put in front. */
    PREFIX("Add prefix", 1),

    /** {@code pattern} = the text put on the end. */
    SUFFIX("Add suffix", 1),

    /**
     * {@code pattern} = start index (zero-based), {@code replacement} = length. A range past the
     * end of the value is clamped rather than failing - truncating a short value is what was meant.
     */
    SUBSTRING("Substring", 2),

    TO_DATE("Parse as date", 2),

    TO_NUMBER("Parse as number", 1),

    TO_BOOLEAN("Parse as boolean", 1),

    FORMAT("Format", 1),

    CUSTOM_EXPRESSION("Custom expression", 0),

    REDACT("Redact", 0),
    HASH("SHA-256 hash", 0),
    NULLIFY("Set to null", 0),
    FAKE_NAME("Synthetic name", 0),
    FAKE_EMAIL("Synthetic email", 0);

    private final String label;
    /**
     * -- GETTER --
     * How many of
     *  /
     *  this step reads.
     */
    private final int argumentCount;

    TransformationType(String label, int argumentCount) {
        this.label = label;
        this.argumentCount = argumentCount;
    }

    /** True when {@code pattern} must be present - the step has nothing to do without it. */
    public boolean requiresPattern() {
        return argumentCount >= 1 && this != TO_NUMBER && this != TO_BOOLEAN;
    }

    /** True when {@code replacement} must be present. */
    public boolean requiresReplacement() {
        return this == REPLACE || this == REGEX_REPLACE || this == SUBSTRING;
    }
}
