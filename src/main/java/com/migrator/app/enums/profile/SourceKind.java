package com.migrator.app.enums.profile;

/**
 * What a profile reads from (platform review §8).
 *
 * <p>This enum is the whole of the review's §8 decision. Before it, {@code source_connection_id} was
 * {@code NOT NULL} and pointed at {@code db_connections}, which built "the source is a PostgreSQL
 * database" into the profile table itself - and left Excel import with two bad options: a parallel
 * profile table, or a column the schema calls mandatory that the code quietly treats as optional.
 * Both end as a second migration system beside the first.</p>
 *
 * <p>The rule that follows from it, and the one that matters: <b>nothing downstream of the reader
 * may branch on this value.</b> Table mappings, column mappings, transformations, validation,
 * lookups, the identity map and the failed-record queue are already written against rows with named
 * columns, and they stay that way. A source kind chooses an implementation of
 * {@code SourceReader}; it does not choose a code path through the engine.</p>
 *
 * <p>The values beyond the first two are not here yet on purpose. CSV and API are named in the
 * review as the direction, and a constant nothing can set is dead schema - they arrive with the
 * reader that implements them.</p>
 */
public enum SourceKind {

    /** A PostgreSQL connection. Requires {@code source_connection_id}. */
    DATABASE("Database"),

    /** An uploaded workbook. Requires {@code excel_source_id}; each sheet is a source dataset. */
    EXCEL("Excel workbook");

    private final String label;

    SourceKind(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean isDatabase() {
        return this == DATABASE;
    }
}
