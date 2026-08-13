package com.migrator.app.enums.console;

import com.migrator.app.enums.rbac.PermissionAction;
import lombok.Getter;

/**
 * What a console statement does, and therefore what it takes to be allowed to run it.
 *
 * <p>The console is one screen, but "run a SELECT" and "run a DROP TABLE" are not one privilege.
 * Rather than invent a second permission vocabulary for it, each kind maps onto the four actions
 * the RBAC screen already grants on every module: reading needs VIEW, adding needs CREATE,
 * changing needs UPDATE, and removing needs DELETE. So a role with VIEW on SQL_CONSOLE is a
 * read-only console, and no extra wiring was needed to say so.</p>
 *
 * <p>{@link #alwaysDestructive} marks the statements that are worth a confirmation prompt no
 * matter how they are written - a TRUNCATE or a DROP has no "safe" form the way an UPDATE with a
 * WHERE clause does.</p>
 */
@Getter
public enum StatementKind {

    /** SELECT, WITH ... SELECT, EXPLAIN, SHOW, TABLE, VALUES. */
    READ("Read", PermissionAction.VIEW, false),
    INSERT("Insert", PermissionAction.CREATE, false),
    UPDATE("Update", PermissionAction.UPDATE, false),
    DELETE("Delete", PermissionAction.DELETE, false),
    TRUNCATE("Truncate", PermissionAction.DELETE, true),

    /** CREATE TABLE / INDEX / VIEW / anything else that adds a schema object. */
    CREATE("Create", PermissionAction.CREATE, false),
    ALTER("Alter", PermissionAction.UPDATE, false),
    DROP("Drop", PermissionAction.DELETE, true),

    /** BEGIN / COMMIT / ROLLBACK / SET / RESET - scoped to the session, harmless on their own. */
    SESSION("Session", PermissionAction.VIEW, false),

    /**
     * Anything the analyzer does not recognise, which includes GRANT, VACUUM and every extension's
     * own syntax. Deliberately the most restrictive mapping: an unrecognised statement is assumed
     * to be the most dangerous thing it could be, never the least.
     */
    OTHER("Other", PermissionAction.DELETE, true);

    /** Shown in the confirmation dialog and the history list. */
    private final String label;

    /** The action a role must hold on {@code SQL_CONSOLE} for this statement to run. */
    private final PermissionAction requiredAction;

    /** True when the statement warrants confirming regardless of how it is written. */
    private final boolean alwaysDestructive;

    StatementKind(String label, PermissionAction requiredAction, boolean alwaysDestructive) {
        this.label = label;
        this.requiredAction = requiredAction;
        this.alwaysDestructive = alwaysDestructive;
    }

    /** True when the statement returns rows rather than a count - drives which result panel shows. */
    public boolean returnsRows() {
        return this == READ;
    }
}
