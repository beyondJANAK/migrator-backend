package com.migrator.app.service.migration.source;

import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.excel.ExcelSource;
import com.migrator.app.enums.profile.SourceKind;

/**
 * Where a run reads from, whatever that turns out to be (platform review §8).
 *
 * <p>The engine holds one of these and never looks inside it. That is the point: before this, every
 * reader call took a {@code DbConnection}, so "the source is a database" was in the signature of
 * every method the engine called - and adding Excel would have meant either overloading all of them
 * or passing null and remembering not to use it.</p>
 *
 * <p>Exactly one of the two references is set, and {@link #kind()} says which. That is checked at
 * construction rather than trusted, because a handle with neither - or with both - is a bug that
 * would otherwise surface as a {@code NullPointerException} several layers down, on a background
 * thread, halfway through a migration.</p>
 */
public record SourceHandle(SourceKind kind, DbConnection connection, ExcelSource excel) {

    public SourceHandle {
        if (kind == null) {
            throw new IllegalArgumentException("A source handle needs a kind.");
        }
        if (kind == SourceKind.DATABASE && connection == null) {
            throw new IllegalArgumentException("A database source needs a connection.");
        }
        if (kind == SourceKind.EXCEL && excel == null) {
            throw new IllegalArgumentException("An Excel source needs an uploaded workbook.");
        }
        if (connection != null && excel != null) {
            throw new IllegalArgumentException("A source is one thing or the other, not both.");
        }
    }

    public static SourceHandle ofDatabase(DbConnection connection) {
        return new SourceHandle(SourceKind.DATABASE, connection, null);
    }

    public static SourceHandle ofExcel(ExcelSource excel) {
        return new SourceHandle(SourceKind.EXCEL, null, excel);
    }

    /**
     * The connection, for the few places that genuinely need one.
     *
     * <p>Deliberately awkward to reach. Anything in the engine that calls this is branching on
     * source kind, which is the thing §8 forbids - the only legitimate callers are inside a database
     * reader, which already knows what it is.</p>
     */
    public DbConnection requireConnection() {
        if (connection == null) {
            throw new IllegalStateException(
                    "This source is " + kind.getLabel() + ", not a database connection.");
        }
        return connection;
    }

    public ExcelSource requireExcel() {
        if (excel == null) {
            throw new IllegalStateException(
                    "This source is " + kind.getLabel() + ", not an uploaded workbook.");
        }
        return excel;
    }

    /** A name for the source that reads sensibly in a log line or an error message. */
    public String describe() {
        return kind == SourceKind.DATABASE ? connection.getName() : excel.getFileName();
    }
}
