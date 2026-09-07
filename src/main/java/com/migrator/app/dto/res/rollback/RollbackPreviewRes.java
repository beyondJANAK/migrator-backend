package com.migrator.app.dto.res.rollback;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * What a rollback would do, before it does it (slice 16).
 *
 * <p>Its own endpoint, and the screen is expected to show it before offering the button. This is
 * the only irreversible operation in the platform — everything else either adds rows or fails —
 * so "how many rows, in which tables, in what order" is not a nicety, it is the information
 * somebody needs in order to consent.</p>
 *
 * <p>When {@link #eligible} is false the {@link #issues} say why, per table where that applies.
 * The preview is still worth returning in that case: seeing which two mappings out of nine are the
 * problem is what tells somebody whether to fix the profile or clean up by hand.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RollbackPreviewRes {

    private Long runId;

    private String profileName;

    private String destinationConnectionName;

    private String destinationEnvironmentName;

    /** Worth a second look before deleting: production is where this matters most. */
    private boolean destinationProduction;

    /** True when every table can be undone exactly. False means nothing will be deleted at all. */
    private boolean eligible;

    /**
     * Everything blocking the rollback.
     *
     * <p>All of them, not the first. Fixing one mapping and being told about the next one is three
     * round trips through a destructive-operation dialog.</p>
     */
    private List<RollbackIssueRes> issues;

    /** Reverse write order — the order the delete would happen in. */
    private List<RollbackTableRes> tables;

    /** The total across {@link #tables}, so the dialog can lead with one number. */
    private long totalRows;

    /**
     * Every run whose rows this would remove.
     *
     * <p>More than one when the run was paused and resumed: each attempt records its own rows under
     * its own run id, so undoing the last attempt alone would leave everything the earlier ones
     * wrote. The chain is followed to its start.</p>
     */
    private List<Long> runChain;

    /** Set once the run has been rolled back, so the screen can say so instead of offering it again. */
    private boolean alreadyRolledBack;
}
