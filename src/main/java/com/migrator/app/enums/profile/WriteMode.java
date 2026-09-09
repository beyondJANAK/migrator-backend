package com.migrator.app.enums.profile;

public enum WriteMode {

    /** Insert, letting the destination assign primary keys. The safe default. */
    INSERT("Insert", false),

    INSERT_WITH_IDS("Insert with existing IDs", false),

    /** Update matching rows only; a source row with no match is not inserted. */
    UPDATE("Update", true),

    /** Insert, and update instead when a row with the same key already exists. */
    UPSERT("Upsert", true);

    private final String label;
    private final boolean requiresKeyColumns;

    WriteMode(String label, boolean requiresKeyColumns) {
        this.label = label;
        this.requiresKeyColumns = requiresKeyColumns;
    }

    public String getLabel() {
        return label;
    }

    /** True when the mode has to be told which columns identify an existing row. */
    public boolean requiresKeyColumns() {
        return requiresKeyColumns;
    }

    /** True when the source's primary key values are written through rather than regenerated. */
    public boolean carriesSourceIds() {
        return this == INSERT_WITH_IDS;
    }
}
