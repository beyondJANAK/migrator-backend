package com.migrator.app.enums.rbac;

/**
 * The action set a role can be granted on a module. Deliberately small and fixed - modules and
 * roles are dynamic (rows in a table), but the verbs are part of the application contract and
 * are compiled in so both the backend guard and the frontend button-gating agree on them.
 */
public enum PermissionAction {
    VIEW,
    CREATE,
    UPDATE,
    DELETE
}
