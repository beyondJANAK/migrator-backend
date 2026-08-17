package com.migrator.app.enums.profile;

/**
 * How one destination column gets its value (Project_Requirement.md §9).
 *
 * <p>The type is what decides which of the mapping row's optional fields are meaningful, so it is
 * stored explicitly rather than inferred from which fields happen to be filled in. Inferring would
 * make a half-edited row ambiguous - a mapping with both a source column and an expression would
 * have no defined answer - and would leave stale values silently in effect after the user changed
 * their mind.</p>
 *
 * <p>Every type still honours the row's {@code defaultValue}: it is what the destination receives
 * when the computed value comes out null, which is §9's "Null handling" case
 * ({@code NULL -> Unknown}).</p>
 */
public enum ColumnMappingType {

    /** One source column copied across, renamed if the names differ. The ordinary case. */
    DIRECT("Direct"),

    /** A fixed value written into every row - §9 "Constant Values". Ignores the source entirely. */
    CONSTANT("Constant"),

    /** Several source columns joined with a separator - §9's {@code first_name + last_name}. */
    MERGE("Merge"),

    /** One source column cut on a delimiter, this mapping taking one part - §9's address split. */
    SPLIT("Split"),

    /** A SpEL expression over the source row - §9 "Expression-based Mapping". */
    EXPRESSION("Expression"),

    /**
     * §11 - the source value is a business key, and what gets written is the destination row's
     * primary key found by looking it up. The detail lives in a {@code ProfileLookupRule} beside
     * the mapping rather than in six more nullable columns on it.
     */
    LOOKUP("Lookup");

    private final String label;

    ColumnMappingType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** True when the mapping reads {@code sourceColumn}; the others read their own fields. */
    public boolean usesSingleSource() {
        return this == DIRECT || this == SPLIT || this == LOOKUP;
    }

    /** True when the mapping is completed by a {@code ProfileLookupRule} row. */
    public boolean needsLookupRule() {
        return this == LOOKUP;
    }
}
