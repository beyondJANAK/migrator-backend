package com.migrator.app.enums.profile;

/**
 * One step in a column's transformation pipeline (Project_Requirement.md §12).
 *
 * <p>A pipeline rather than a single choice, because the real cases compose: trim, then uppercase,
 * then replace. Each step takes the value the previous one produced, so the order the user puts
 * them in is part of the configuration and not an implementation detail.</p>
 *
 * <p>Merge, split and default-value are deliberately <b>not</b> here even though §12 lists them.
 * They are properties of where the value comes from, not of what is done to it once it has been
 * fetched, and they already live on the column mapping itself as {@link ColumnMappingType#MERGE},
 * {@link ColumnMappingType#SPLIT} and the mapping's {@code defaultValue}. Having them in two places
 * would mean two answers to the same question.</p>
 *
 * <p>Each step reads at most two arguments, carried as {@code pattern} and {@code replacement} on
 * the row. What they mean per type is documented on each constant; numeric arguments travel as text
 * and are parsed by the engine, which keeps one shape of row for every step.</p>
 */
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

    /**
     * §12 "Date Conversion". {@code pattern} = the format the source is written in,
     * {@code replacement} = the format to produce, or empty for a real date/timestamp value.
     */
    TO_DATE("Parse as date", 2),

    /** §12 "Number Conversion". {@code pattern} = decimal places, optional. */
    TO_NUMBER("Parse as number", 1),

    /**
     * §12 "Boolean Conversion". {@code pattern} = a comma-separated list of values meaning true
     * (defaulting to {@code true,t,yes,y,1}); anything else that is not null becomes false.
     */
    TO_BOOLEAN("Parse as boolean", 1),

    /** §12 "String Formatting". {@code pattern} is a template, {@code {value}} standing for it. */
    FORMAT("Format", 1),

    /** §12 "Custom Expressions". {@code expression} is SpEL over the row and {@code #value}. */
    CUSTOM_EXPRESSION("Custom expression", 0);

    private final String label;
    private final int argumentCount;

    TransformationType(String label, int argumentCount) {
        this.label = label;
        this.argumentCount = argumentCount;
    }

    public String getLabel() {
        return label;
    }

    /** How many of {@code pattern} / {@code replacement} this step reads. */
    public int getArgumentCount() {
        return argumentCount;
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
