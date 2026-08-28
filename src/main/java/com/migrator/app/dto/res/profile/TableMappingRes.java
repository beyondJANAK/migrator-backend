package com.migrator.app.dto.res.profile;

import com.migrator.app.enums.profile.DuplicateAction;
import com.migrator.app.enums.profile.KeyStrategy;
import com.migrator.app.enums.profile.WriteMode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * One saved table mapping, with the state of the column work underneath it.
 *
 * <p>{@link #columnCount} being zero is the thing the wizard has to be able to show: a table that
 * is included in the run but has no columns mapped would migrate nothing, and that is invisible
 * from the table row alone.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TableMappingRes {

    private Long id;

    private Long profileId;

    private String sourceSchema;

    private String sourceTable;

    private String destinationSchema;

    private String destinationTable;

    private boolean included;

    private int executionOrder;

    private long columnCount;

    private long includedColumnCount;

    // --- primary key handling (§10) and table-scoped validation (§13) -------------------------

    private WriteMode writeMode;

    private String keyColumns;

    private DuplicateAction duplicateAction;

    private boolean resetSequence;

    private boolean detectDuplicateRows;

    private boolean validateForeignKeys;

    /**
     * A numeric source column whose total reconciliation compares across the two databases
     * (platform review §41). Null on most tables — a checksum is opt-in per table.
     */
    private String reconcileChecksumColumn;

    // --- cross-table identity (docs/RELATIONSHIPS.md §2, §5, §7) ------------------------------

    private String logicalEntity;

    private String sourceBusinessKey;

    /** Null when the mapping takes the profile's default; {@link #effectiveKeyStrategy} resolves it. */
    private KeyStrategy keyStrategy;

    /**
     * What this mapping will actually do, with the profile's default already applied - so the
     * screen and the engine read the same answer rather than each re-deriving the fallback.
     */
    private KeyStrategy effectiveKeyStrategy;

    private String keySourceColumn;

    /** §5 - the source tables joined into this one. Never null; empty when there are none. */
    private List<SourceJoinRes> sourceJoins;
}
