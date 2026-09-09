package com.migrator.app.enums.rbac;

public enum ModuleCode {

    DASHBOARD,
    USERS,
    ROLES,
    PROJECTS,
    AUDIT_LOGS,

    SETTINGS,

    ENVIRONMENTS,
    CONNECTIONS,
    /**
     * The SQL console. Its four actions are not the usual CRUD-on-a-screen: VIEW runs reads,
     * CREATE runs INSERT and CREATE, UPDATE runs UPDATE and ALTER, DELETE runs DELETE, TRUNCATE
     * and DROP. Granting VIEW alone is how you give someone a read-only console.
     */
    SQL_CONSOLE,
    MIGRATION_PROFILES,
    MIGRATIONS,
    EXCEL_IMPORT,
    FAILED_RECORDS,
    MIGRATION_HISTORY,
    REPORTS;

    /** The stored {@code app_modules.code}. Named for the reader at the call site. */
    public String code() {
        return name();
    }
}
