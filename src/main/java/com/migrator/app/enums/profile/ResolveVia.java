package com.migrator.app.enums.profile;

import lombok.Getter;

/**
 * Where a foreign-key lookup finds its answer (docs/RELATIONSHIPS.md §3).
 *
 * <p>Two mechanisms that look alike and fail differently. Querying the destination works only when
 * the natural key survived into the destination as a column - and often it did not, because the
 * migration normalised it away or the key was composite and half of it went to another table. The
 * identity map is captured at write time, so it holds regardless of what the destination schema
 * kept, and it is a hash lookup rather than a query per row.</p>
 */
@Getter
public enum ResolveVia {

    /** Search the destination table for a row matching the source value. The behaviour built in §11. */
    DESTINATION_QUERY("Query the destination"),

    /**
     * Read the key this run already recorded for that business key. Needs the entity to be named
     * by some table mapping in the same profile - nothing else knows what to look up.
     */
    IDENTITY_MAP("Use the key this run assigned");

    private final String label;

    ResolveVia(String label) {
        this.label = label;
    }

    /** True when the rule has to name a destination table, match column and return column. */
    public boolean queriesDestination() {
        return this == DESTINATION_QUERY;
    }
}
