package com.migrator.app.constants;

/**
 * Module codes referenced by {@code @RequiresPermission} guards. The rows in {@code app_modules}
 * are the source of truth (an admin can rename or reorder them); these constants exist so guards
 * are compile-checked against typos rather than carrying loose string literals.
 *
 * <p>Keep in sync with the seeder and with the frontend's module-code constants.</p>
 */
public final class ModuleCodes {

    private ModuleCodes() {
    }

    // --- SYSTEM scope: one instance for the whole app ---
    public static final String DASHBOARD = "DASHBOARD";
    public static final String USERS = "USERS";
    public static final String ROLES = "ROLES";
    public static final String PROJECTS = "PROJECTS";
    public static final String AUDIT_LOGS = "AUDIT_LOGS";

    // --- PROJECT scope: exists inside a project, permissions resolved per project ---
    public static final String ENVIRONMENTS = "ENVIRONMENTS";
    public static final String CONNECTIONS = "CONNECTIONS";
    /**
     * The SQL console. Its four actions are not the usual CRUD-on-a-screen: VIEW runs reads,
     * CREATE runs INSERT and CREATE, UPDATE runs UPDATE and ALTER, DELETE runs DELETE, TRUNCATE
     * and DROP. Granting VIEW alone is how you give someone a read-only console.
     */
    public static final String SQL_CONSOLE = "SQL_CONSOLE";
    public static final String MIGRATION_PROFILES = "MIGRATION_PROFILES";
    public static final String MIGRATIONS = "MIGRATIONS";
    public static final String EXCEL_IMPORT = "EXCEL_IMPORT";
    public static final String FAILED_RECORDS = "FAILED_RECORDS";
    public static final String MIGRATION_HISTORY = "MIGRATION_HISTORY";
    public static final String REPORTS = "REPORTS";
}
