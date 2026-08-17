package com.migrator.app.enums.profile;

/**
 * How rows reach the destination table (Project_Requirement.md §10 "Primary Key Handling").
 *
 * <p>The four modes differ in what they do about the primary key, which is the one decision that
 * cannot be got wrong quietly. {@link #INSERT} lets the destination generate its own ids and is the
 * safe default; {@link #INSERT_WITH_IDS} carries the source's ids across, which is what makes a
 * migration re-runnable and foreign keys resolvable without a lookup, at the cost of having to
 * resynchronise the sequence afterwards. {@link #UPDATE} and {@link #UPSERT} both need key columns
 * to match on - without them there is no answer to "which existing row is this", so the profile is
 * refused rather than guessed at.</p>
 */
public enum WriteMode {

    /** Insert, letting the destination assign primary keys. The safe default. */
    INSERT("Insert", false),

    /**
     * Insert including the source's own primary key values (§10 "Existing IDs"). The sequence
     * behind a serial column does not move when a value is supplied explicitly, so the next
     * insert after the migration would collide - see {@code resetSequence} on the table mapping.
     */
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
