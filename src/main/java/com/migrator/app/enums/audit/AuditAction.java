package com.migrator.app.enums.audit;

/**
 * What an audit row records (Project_Requirement.md §23).
 *
 * <p>Two kinds of fact in one list, and deliberately so. The first four are written by the database
 * triggers in {@code database/AuditLog.sql} - a row changed, and here is how. The last three are
 * written by the application, because a sign-in changes no row and no trigger can see one.</p>
 *
 * <p>They share a table because the question anybody asks of an audit trail is "what happened around
 * half past two on Tuesday", and answering that from two tables with two orderings produces two half
 * answers. The {@code action} column tells them apart where it matters.</p>
 *
 * <p>Kept in step with the {@code audit_logs_action_check} constraint, which is the real enforcement
 * - this enum is how the application talks about the values, not what permits them.</p>
 */
public enum AuditAction {

    INSERT,
    UPDATE,
    DELETE,
    TRUNCATE,

    LOGIN,
    LOGOUT,

    /**
     * A sign-in that was refused.
     *
     * <p>Recorded for the same reason the successful ones are: a run of these is the only signal
     * this application has that somebody is guessing at an account, and it is worth nothing unless
     * it sits beside the login that eventually worked.</p>
     */
    LOGIN_FAILED
}
