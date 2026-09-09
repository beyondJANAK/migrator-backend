package com.migrator.app.enums.profile;

public enum ValidationRuleType {

    REQUIRED("Required", false, false),

    /** {@code maxValue} = the longest the value may be. */
    MAX_LENGTH("Maximum length", false, true),

    /** {@code minValue} = the shortest the value may be. */
    MIN_LENGTH("Minimum length", true, false),

    DATA_TYPE("Matches the destination type", false, false),

    NUMERIC("Is a number", false, false),

    DATE("Is a date", false, false),

    /** {@code pattern} = a regular expression the whole value must match. */
    PATTERN("Matches a pattern", false, false),

    /** {@code minValue} and {@code maxValue} bound a numeric or date value. */
    RANGE("Within a range", true, true),

    /** {@code pattern} = a comma-separated list of the values allowed. */
    IN_LIST("One of a list", false, false),

    UNIQUE("Unique in the destination", false, false),

    FOREIGN_KEY("Foreign key exists", false, false);

    private final String label;
    private final boolean usesMinValue;
    private final boolean usesMaxValue;

    ValidationRuleType(String label, boolean usesMinValue, boolean usesMaxValue) {
        this.label = label;
        this.usesMinValue = usesMinValue;
        this.usesMaxValue = usesMaxValue;
    }

    public String getLabel() {
        return label;
    }

    public boolean usesMinValue() {
        return usesMinValue;
    }

    public boolean usesMaxValue() {
        return usesMaxValue;
    }

    /** True when {@code pattern} must be present for the rule to mean anything. */
    public boolean requiresPattern() {
        return this == PATTERN || this == IN_LIST || this == FOREIGN_KEY;
    }

    /** True when the check has to ask the destination database, not just look at the value. */
    public boolean readsDestination() {
        return this == UNIQUE || this == FOREIGN_KEY;
    }
}
