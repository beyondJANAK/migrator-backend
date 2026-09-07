package com.migrator.app.dto.res.rollback;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * What a rollback actually removed (slice 16).
 *
 * <p>Reports partial success honestly. A rollback runs one transaction per table in reverse
 * dependency order, so a failure part-way leaves the tables it had already cleared cleared — and
 * because those are the children, what remains is a consistent destination, not a broken one.
 * {@link #stoppedAtTable} names where it got to, and running the rollback again resumes from there:
 * a table's identity-map rows are removed with its data, so a second attempt has nothing to redo.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RollbackResultRes {

    private Long runId;

    private boolean complete;

    private long deletedRows;

    private int tablesCleared;

    /** Per table, with {@code cleared} set — so a partial result shows exactly how far it got. */
    private List<RollbackTableRes> tables;

    /** The table the rollback stopped at, or null when it finished. */
    private String stoppedAtTable;

    /** Why it stopped, in the destination database's own words. Null when it finished. */
    private String error;
}
