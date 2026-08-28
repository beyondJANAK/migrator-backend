package com.migrator.app.core.storage;

/** Bucket names used by this app. Ensured to exist on startup by MinioConfig. */
public class StorageBuckets {
    public static final String EXCEL_IMPORTS = "excel-imports";
    /** Company logo, for the letterhead on exported reports. */
    public static final String BRANDING = "branding";
    public static final String FAILED_RECORDS_EXPORTS = "failed-records-exports";
    public static final String REPORTS = "reports";

    public static final String[] ALL = { EXCEL_IMPORTS, FAILED_RECORDS_EXPORTS, REPORTS, BRANDING };
}
