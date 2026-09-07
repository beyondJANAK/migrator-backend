package com.migrator.app.enums.migration;

import lombok.Getter;

/**
 * Why a run cannot be rolled back (slice 16).
 *
 * <p>An enum rather than free text because every one of these is a <b>refusal to delete</b>, and a
 * refusal has to be specific enough to act on. "This run cannot be rolled back" tells somebody
 * nothing; "the customers mapping writes in Upsert mode, so the platform cannot tell which rows it
 * created" tells them to change the mapping or clean up by hand.</p>
 *
 * <p>Every value here exists because of something the engine genuinely does. None of them are
 * defensive guesses — see the note on each.</p>
 */
@Getter
public enum RollbackBlocker {

    /** The run has no mapping snapshot, so there is no record of what it wrote or in what order. */
    NO_SNAPSHOT("This run recorded no mapping snapshot, so there is nothing to roll back against."),

    /** Rolling back while the engine is still writing would race it for the same rows. */
    RUN_NOT_FINISHED("The run is still going. Cancel or wait for it to finish first."),

    ALREADY_ROLLED_BACK("This run has already been rolled back."),

    /**
     * The identity map was released after the run succeeded.
     *
     * <p>{@code releaseIdentityMap} exists to reclaim the largest table this platform produces, and
     * it does exactly what it says. Once it has run, nothing anywhere records which rows in the
     * destination came from this migration — so a rollback would have to guess, and it will not.
     * The same message covers a run made before rollback existed, because the two are indistinguish-
     * able from here and call for the same response.</p>
     */
    NOTHING_RECORDED(
            "This run wrote rows but none of their keys are recorded, so which rows in the "
                    + "destination came from it is no longer known. Either its identity map was "
                    + "released, or it ran before rollback was supported."),

    /**
     * A table was written in {@code UPDATE} or {@code UPSERT} mode.
     *
     * <p>The important one. Both modes can touch a row that was already in the destination, and the
     * identity map records the key either way — an {@code on conflict do update} returns a row
     * whether it inserted or matched. So for these tables the map is not "rows this run created",
     * and deleting from it would destroy rows the migration never made.</p>
     */
    WRITE_MODE_MAY_HAVE_MATCHED(
            "This table was written in a mode that can update rows that were already there, "
                    + "so the platform cannot tell which rows it created."),

    /**
     * A table wrote rows but none of them reached the identity map.
     *
     * <p>Evidence-based rather than inferred from the schema. The engine can only capture a
     * destination key from a {@code returning} clause on a single-column primary key; a table with a
     * composite key, or none, writes rows and captures nothing. Rather than re-derive that from the
     * catalogue, this compares what the run says it wrote against what the map actually holds.</p>
     */
    NO_RECORDED_KEYS(
            "This table wrote rows, but none of their keys were recorded — either the destination "
                    + "table has no single-column primary key, or this run predates rollback "
                    + "support.");

    private final String message;

    RollbackBlocker(String message) {
        this.message = message;
    }

}
