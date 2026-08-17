package com.migrator.app.enums.profile;

/**
 * A check applied to one column's value before the row is written (Project_Requirement.md §13).
 *
 * <p>Validation runs on the value the transformation pipeline produced, not on the raw source: the
 * point is to check what would actually be written. Each rule carries a severity, so the same check
 * can be a warning while the data is being understood and an error once it is.</p>
 *
 * <p>§13's "Unique constraints", "Foreign keys", "Primary keys" and "Duplicate rows" are checks
 * against the <b>destination</b> rather than against a value in isolation, and three of them are
 * table-scoped rather than column-scoped. {@link #UNIQUE} and {@link #FOREIGN_KEY} are here because
 * they are asked of one column; duplicate-row and primary-key detection live on the table mapping,
 * where the key columns that define them already are.</p>
 */
public enum ValidationRuleType {

    /** §13 "Required fields". A null or blank value breaks the rule. No arguments. */
    REQUIRED("Required", false, false),

    /** {@code maxValue} = the longest the value may be. */
    MAX_LENGTH("Maximum length", false, true),

    /** {@code minValue} = the shortest the value may be. */
    MIN_LENGTH("Minimum length", true, false),

    /** §13 "Data type" - the value must parse as the destination column's type. No arguments. */
    DATA_TYPE("Matches the destination type", false, false),

    /** §13 "Invalid numbers". {@code minValue}/{@code maxValue} bound it when present. */
    NUMERIC("Is a number", false, false),

    /** §13 "Invalid dates". {@code pattern} = the expected format, when the source is text. */
    DATE("Is a date", false, false),

    /** {@code pattern} = a regular expression the whole value must match. */
    PATTERN("Matches a pattern", false, false),

    /** {@code minValue} and {@code maxValue} bound a numeric or date value. */
    RANGE("Within a range", true, true),

    /** {@code pattern} = a comma-separated list of the values allowed. */
    IN_LIST("One of a list", false, false),

    /**
     * §13 "Unique constraints" - no other row already in the destination, nor earlier in this run,
     * holds this value. Costs a query or a running set per row, so it is off unless asked for.
     */
    UNIQUE("Unique in the destination", false, false),

    /**
     * §13 "Foreign keys" - a row with this value exists in the referenced table. Distinct from a
     * lookup rule, which <i>resolves</i> a value; this only asserts that the value already resolves.
     * {@code pattern} = {@code table.column} to check against.
     */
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
