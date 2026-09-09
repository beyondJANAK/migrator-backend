package com.migrator.app.enums.profile;

import lombok.Getter;

@Getter
public enum KeyStrategy {

    /**
     * The destination assigns the key. Safe anywhere, and the only option when the destination
     * schema is not yours to change - at the cost of needing the identity map to resolve
     * references, since the key is not knowable until the row is written.
     */
    DESTINATION_GENERATED("Destination generates it"),

    /**
     * The source's key is written through unchanged, which is what {@code INSERT_WITH_IDS} does.
     * Only valid when the key types agree and no second source feeds the same table with an
     * overlapping key range - there is no ordering trick that makes two colliding id spaces stop
     * colliding.
     */
    PRESERVE_SOURCE("Keep the source's key"),

    /**
     * A UUIDv5 derived from the logical entity plus the business key. Needs a uuid destination key
     * and a destination schema you control, and in exchange removes the map, the lookups and the
     * ordering constraint entirely: every row can compute any other row's key.
     */
    DETERMINISTIC_UUID("Derive a UUID from the business key"),

    /** The key is taken from a named source column that is not the source's own primary key. */
    FROM_SOURCE_COLUMN("Take it from a source column");

    private final String label;

    KeyStrategy(String label) {
        this.label = label;
    }

    /** True when the destination key is knowable before the row is written. */
    public boolean isKnownBeforeWrite() {
        return this != DESTINATION_GENERATED;
    }

    /** True when the strategy is computed from the entity's business key and needs one. */
    public boolean requiresBusinessKey() {
        return this == DETERMINISTIC_UUID;
    }
}
