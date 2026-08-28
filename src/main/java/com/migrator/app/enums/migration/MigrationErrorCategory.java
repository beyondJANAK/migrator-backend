package com.migrator.app.enums.migration;

/**
 * What kind of thing went wrong (platform review §27).
 *
 * <p>Every failure this platform reports carries one of these rather than only a PostgreSQL
 * string. The reason is what a person does next: "four thousand failures" grouped by message is
 * four thousand variations on a sentence, while grouped by category it is "the destination lost a
 * column" or "the source has values the rules reject" - one of which is fixed in a schema and the
 * other in the data. A message is evidence; a category is a decision.</p>
 *
 * <p>These are also the five levels of the review's validation model seen from the other side:
 * {@link #SCHEMA} and {@link #TYPE} are what preflight catches without reading a row,
 * {@link #TRANSFORM} and {@link #VALIDATION} are what the dry run catches by running the rules over
 * real values, {@link #RELATIONSHIP} is lookup resolution, and {@link #CONSTRAINT} is what only the
 * write itself can find.</p>
 */
public enum MigrationErrorCategory {

    /** A table or column named by the profile is not there any more, or cannot be written. */
    SCHEMA("Schema"),

    /** The value cannot be represented in the destination column's type. */
    TYPE("Type"),

    /** A transformation step failed on the value it was given. */
    TRANSFORM("Transformation"),

    /** A validation rule (§13) rejected the transformed value. */
    VALIDATION("Validation"),

    /** A foreign key could not be resolved - the lookup found nothing, or the entity is unwritten. */
    RELATIONSHIP("Relationship"),

    /** The destination refused the row: not-null, unique, foreign key, check. */
    CONSTRAINT("Constraint"),

    /** The database could not be reached, or refused what the platform is allowed to do on it. */
    CONNECTION("Connection");

    private final String label;

    MigrationErrorCategory(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
