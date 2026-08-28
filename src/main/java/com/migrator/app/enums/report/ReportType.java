package com.migrator.app.enums.report;

import lombok.Getter;

/**
 * The reports §18 asks for, plus the one the platform review added.
 *
 * <p>Each answers a different question about a finished run, and they are separate reports rather
 * than sections of one because they are read by different people at different times: the summary is
 * read the moment a run ends, the failure report while somebody works the queue, the performance
 * report when planning the next window, and reconciliation before anyone is told the migration
 * succeeded.</p>
 */
@Getter
public enum ReportType {

    /** §18 - what the run did, table by table. The one read the moment a run ends. */
    MIGRATION_SUMMARY("Migration summary"),

    /** §18 - what failed, grouped by category rather than by message. */
    FAILURE("Failure report"),

    /** §18 - how fast, per table, and where the time actually went. */
    PERFORMANCE("Performance report"),

    /** §18 - what was corrected and retried afterwards, and by whom. */
    RETRY("Retry report"),

    /**
     * Platform review §41 - the only report that checks the destination rather than this platform's
     * own records.
     *
     * <p>Its own type because it is a different <em>kind</em> of claim. The other four report what
     * the engine believes happened; this one goes and counts. "A run that reports success without
     * reconciling has only proved that no statement raised an error."</p>
     */
    RECONCILIATION("Reconciliation");

    private final String label;

    ReportType(String label) {
        this.label = label;
    }

}
