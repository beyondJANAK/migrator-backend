package com.migrator.app.enums.rbac;

/**
 * The screens a permission can be granted on. The rows in {@code app_modules} are the runtime
 * source of truth - an admin can rename or reorder them - but the <em>set of codes</em> is part of
 * the application contract, so it is compiled in.
 *
 * <p>An enum rather than string constants because these are written into every guard: a typo in
 * {@code @RequiresPermission(module = ...)} has to be a compile error, not a check that silently
 * never matches a module and therefore silently denies.</p>
 *
 * <p>Keep in sync with {@code com.migrator.app.seed.RbacSeeder} and the frontend's module-code
 * constants.</p>
 */
public enum ModuleCode {

    // --- SYSTEM scope: one instance for the whole app ---
    DASHBOARD,
    USERS,
    ROLES,
    PROJECTS,
    AUDIT_LOGS,

    /**
     * Company details used on every exported report - name, address, logo.
     *
     * <p>SYSTEM scope, and its own module rather than being folded into {@code USERS}: a letterhead
     * is what the organisation looks like on a document that leaves the building, and the person
     * trusted to set that is not necessarily the person who administers accounts.</p>
     */
    SETTINGS,

    // --- PROJECT scope: exists inside a project, permissions resolved per project ---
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
