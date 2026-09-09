package com.migrator.app.enums.profile;

import lombok.Getter;

@Getter
public enum ResolveVia {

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
