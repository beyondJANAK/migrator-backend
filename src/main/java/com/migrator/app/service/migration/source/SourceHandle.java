package com.migrator.app.service.migration.source;

import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.excel.ExcelSource;
import com.migrator.app.enums.profile.SourceKind;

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
