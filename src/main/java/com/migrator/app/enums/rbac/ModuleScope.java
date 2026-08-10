package com.migrator.app.enums.rbac;

/**
 * Decides which init call a module is returned by, which is what keeps the init payload small.
 *
 * <ul>
 *   <li>{@code SYSTEM} - screens that exist once for the whole app (Dashboard, Users, Roles,
 *       Projects list, Audit Logs). Returned by {@code GET /init}.</li>
 *   <li>{@code PROJECT} - screens that only make sense inside one project (Environments,
 *       Connections, Profiles, Migrations, Reports). Returned by
 *       {@code GET /init/projects/{projectId}} for that project only.</li>
 * </ul>
 */
public enum ModuleScope {
    SYSTEM,
    PROJECT
}
