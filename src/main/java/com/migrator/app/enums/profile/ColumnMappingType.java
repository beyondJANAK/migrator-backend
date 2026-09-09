package com.migrator.app.enums.profile;

public enum ColumnMappingType {

    /** One source column copied across, renamed if the names differ. The ordinary case. */
    DIRECT("Direct"),

    CONSTANT("Constant"),

    MERGE("Merge"),

    SPLIT("Split"),

    EXPRESSION("Expression"),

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
