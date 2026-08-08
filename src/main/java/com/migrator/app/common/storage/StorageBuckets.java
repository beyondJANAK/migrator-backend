package com.migrator.app.common.storage;

/** Bucket names used by this app. Ensured to exist on startup by MinioConfig. */
public class StorageBuckets {
    public static final String EXCEL_IMPORTS = "excel-imports";
    public static final String FAILED_RECORDS_EXPORTS = "failed-records-exports";
    public static final String REPORTS = "reports";

    public static final String[] ALL = { EXCEL_IMPORTS, FAILED_RECORDS_EXPORTS, REPORTS };
}
