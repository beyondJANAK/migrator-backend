package com.migrator.app.enums.migration;

/**
 * Where a migration run is (Project_Requirement.md §15).
 *
 * <p>Eight states rather than five, because pausing and cancelling are <b>requests</b> rather than
 * events. The orchestrator is inside a batch when one arrives and finishing that batch is the whole
 * point - a run torn down mid-write would leave rows the checkpoint does not know about. So the
 * request is recorded, the loop sees it at the next safe boundary, and the run moves to the settled
 * state itself. A UI that showed "paused" the instant the button was pressed would be describing
 * something that has not happened yet.</p>
 */
public enum MigrationStatus {

    /** Accepted, waiting for an execution slot. The executor's queue is what it is waiting in. */
    PENDING("Queued", false),
    AWAITING_APPROVAL("Awaiting approval", false),

    RUNNING("Running", false),

    /** Pause requested; the current batch is being finished first. */
    PAUSING("Pausing", false),

    /**
     * Stopped cleanly at a batch boundary, with a checkpoint. Resumable - and resumable across an
     * application restart, since the checkpoint is a row rather than a thread that is parked.
     */
    PAUSED("Paused", false),

    CANCELLING("Cancelling", false),

    /** Stopped at the user's request. What was written stays written; it is not a rollback. */
    CANCELLED("Cancelled", true),

    COMPLETED("Completed", true),

    /** Stopped by something that was not a row-level problem - the destination went away. */
    FAILED("Failed", true);

    private final String label;
    private final boolean terminal;

    MigrationStatus(String label, boolean terminal) {
        this.label = label;
        this.terminal = terminal;
    }

    public String getLabel() {
        return label;
    }

    /** True when nothing further will happen to this run on its own. */
    public boolean isTerminal() {
        return terminal;
    }

    /** True while the run holds an execution slot. */
    public boolean isActive() {
        return this == PENDING || this == RUNNING || this == PAUSING || this == CANCELLING;
    }

    /** Pausing is only meaningful for a run that is actually going. */
    public boolean canPause() {
        return this == RUNNING || this == PENDING;
    }

    public boolean canResume() {
        return this == PAUSED || this == FAILED;
    }

    /** Cancelling a paused run is legitimate - it is how a run is abandoned rather than resumed. */
    public boolean canCancel() {
        return !terminal;
    }
}
