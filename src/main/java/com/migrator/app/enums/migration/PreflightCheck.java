package com.migrator.app.enums.migration;

/**
 * The preflight check list (platform review §20), as a closed set.
 *
 * <p>Preflight is not the dry run's first phase - it is its own step that runs before <b>every</b>
 * execution, real ones included. What it catches is a destination column renamed after the profile
 * was written, which is not a data problem and must not need a full pass over the source to
 * surface.</p>
 *
 * <p>An enum rather than free text so the screen can group, filter and explain findings without
 * parsing sentences, and so a check cannot quietly change identity when its wording improves.</p>
 */
public enum PreflightCheck {

    CONNECTION_MISSING("Connection deleted", MigrationErrorCategory.CONNECTION),
    CONNECTION_DISABLED("Connection disabled", MigrationErrorCategory.CONNECTION),
    CONNECTION_UNREACHABLE("Database unreachable", MigrationErrorCategory.CONNECTION),
    /** The destination is READ_ONLY, so a real run could not write even though a dry run can read. */
    DESTINATION_READ_ONLY("Destination is read-only", MigrationErrorCategory.CONNECTION),
    /** The destination environment is marked production - a real run needs explicit confirmation. */
    DESTINATION_PRODUCTION("Destination is production", MigrationErrorCategory.CONNECTION),

    NOTHING_MAPPED("Nothing to migrate", MigrationErrorCategory.SCHEMA),
    SOURCE_TABLE_MISSING("Source table missing", MigrationErrorCategory.SCHEMA),
    DESTINATION_TABLE_MISSING("Destination table missing", MigrationErrorCategory.SCHEMA),
    SOURCE_COLUMN_MISSING("Source column missing", MigrationErrorCategory.SCHEMA),
    DESTINATION_COLUMN_MISSING("Destination column missing", MigrationErrorCategory.SCHEMA),
    JOINED_TABLE_MISSING("Joined source table missing", MigrationErrorCategory.SCHEMA),
    JOIN_COLUMN_MISSING("Join column missing", MigrationErrorCategory.SCHEMA),
    EXECUTION_UNSUPPORTED("Configuration cannot be executed safely", MigrationErrorCategory.SCHEMA),
    NO_COLUMNS_MAPPED("Table has no columns mapped", MigrationErrorCategory.SCHEMA),
    /** A destination column that will not take a null and that nothing fills. */
    REQUIRED_COLUMN_UNMAPPED("Required column not filled", MigrationErrorCategory.SCHEMA),
    /** A column the destination computes for itself; writing to it fails on every row. */
    GENERATED_COLUMN_MAPPED("Generated column mapped", MigrationErrorCategory.SCHEMA),

    UNSUPPORTED_TYPE("Type not supported", MigrationErrorCategory.TYPE),
    RISKY_TYPE("Type needs care", MigrationErrorCategory.TYPE),
    TYPE_MISMATCH("Types differ", MigrationErrorCategory.TYPE),

    FOREIGN_KEY_CYCLE("Foreign keys form a cycle", MigrationErrorCategory.RELATIONSHIP),
    /** A parent table referenced by the destination that this profile does not write. */
    UNWRITTEN_PARENT("Referenced table not in this profile", MigrationErrorCategory.RELATIONSHIP),
    LOOKUP_TABLE_MISSING("Lookup table missing", MigrationErrorCategory.RELATIONSHIP),
    LOOKUP_COLUMN_MISSING("Lookup column missing", MigrationErrorCategory.RELATIONSHIP),
    ENTITY_NOT_PRODUCED("Entity not produced by this profile", MigrationErrorCategory.RELATIONSHIP),
    ENTITY_ORDER("Entity written after it is needed", MigrationErrorCategory.RELATIONSHIP),

    /** No single-column primary key on the source, so a run cannot checkpoint inside this table. */
    NOT_RESUMABLE("Table cannot be resumed part-way", MigrationErrorCategory.SCHEMA),

    KEY_COLUMNS_MISSING("Key columns not in the destination", MigrationErrorCategory.SCHEMA),
    BUSINESS_KEY_COLUMN_MISSING("Business key column missing", MigrationErrorCategory.SCHEMA);

    private final String title;
    private final MigrationErrorCategory category;

    PreflightCheck(String title, MigrationErrorCategory category) {
        this.title = title;
        this.category = category;
    }

    public String getTitle() {
        return title;
    }

    public MigrationErrorCategory getCategory() {
        return category;
    }
}
