package com.migrator.app.enums.profile;

import lombok.Getter;

/**
 * Where the destination row's primary key comes from (docs/RELATIONSHIPS.md §7).
 *
 * <p>The question this makes explicit is the one that decides whether a run needs an identity map
 * at all. Carrying the source's key across, or deriving one deterministically, means a child row
 * can work out its parent's key without the parent existing yet - no map, no lookup, no ordering
 * constraint, and a run that is trivially resumable. Letting the destination generate its own keys
 * means the opposite: the key is only known after the insert, so it has to be recorded against the
 * business key as rows are written and read back by everything that references them.</p>
 *
 * <p>Set on the <b>table mapping</b>, with the profile's value as the default. A single run
 * routinely preserves ids for small reference tables and generates them for the large ones, and a
 * profile-wide switch cannot express that.</p>
 */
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
