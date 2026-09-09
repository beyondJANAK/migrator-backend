package com.migrator.app.enums.migration;

import lombok.Getter;

@Getter
public enum RollbackBlocker {

    /** The run has no mapping snapshot, so there is no record of what it wrote or in what order. */
    NO_SNAPSHOT("This run recorded no mapping snapshot, so there is nothing to roll back against."),

    /** Rolling back while the engine is still writing would race it for the same rows. */
    RUN_NOT_FINISHED("The run is still going. Cancel or wait for it to finish first."),

    ALREADY_ROLLED_BACK("This run has already been rolled back."),

    NOTHING_RECORDED(
            "This run wrote rows but none of their keys are recorded, so which rows in the "
                    + "destination came from it is no longer known. Either its identity map was "
                    + "released, or it ran before rollback was supported."),

    WRITE_MODE_MAY_HAVE_MATCHED(
            "This table was written in a mode that can update rows that were already there, "
                    + "so the platform cannot tell which rows it created."),

    NO_RECORDED_KEYS(
            "This table wrote rows, but none of their keys were recorded — either the destination "
                    + "table has no single-column primary key, or this run predates rollback "
                    + "support.");

    private final String message;

    RollbackBlocker(String message) {
        this.message = message;
    }

}
