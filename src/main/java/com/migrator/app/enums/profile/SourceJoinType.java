package com.migrator.app.enums.profile;

import lombok.Getter;

/**
 * How a joined source table is attached to the mapping's own source (docs/RELATIONSHIPS.md §5).
 *
 * <p>The choice is what happens to a base row with no match on the other side: {@link #INNER}
 * drops it, {@link #LEFT} keeps it with nulls for the joined columns. That is a data decision, not
 * a performance one - joining {@code users} to {@code user_profiles} inner-first silently loses
 * every user who never filled one in.</p>
 */
@Getter
public enum SourceJoinType {

    /** Keep only rows that match on both sides. */
    INNER("Only rows present in both"),

    /** Keep every base row; joined columns come out null where there is no match. */
    LEFT("Every row, matched or not");

    private final String label;

    SourceJoinType(String label) {
        this.label = label;
    }

}
