package com.migrator.app.enums.profile;

import lombok.Getter;

/**
 * When a column's value is written (docs/RELATIONSHIPS.md §4).
 *
 * <p>Ordering handles an ordinary parent/child dependency - write the parent table first. It
 * cannot handle a cycle: a self-reference such as {@code employees.manager_id}, or two tables
 * referencing each other. There the row has to be inserted with the foreign key null and filled in
 * by a second pass once every row exists.</p>
 *
 * <p>Per column rather than inferred, because it is only possible where the destination column
 * accepts a null in the meantime.</p>
 */
@Getter
public enum ResolvePhase {

    /** Written with the row. Everything is this unless it cannot be. */
    IMMEDIATE("With the row"),

    /** Left null on insert and filled by a second pass, for a reference the ordering cannot satisfy. */
    DEFERRED("After every row exists");

    private final String label;

    ResolvePhase(String label) {
        this.label = label;
    }

}
