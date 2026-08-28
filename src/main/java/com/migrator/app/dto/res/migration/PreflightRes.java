package com.migrator.app.dto.res.migration;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * Whether this profile could run right now, and what stands in the way (platform review §20).
 *
 * <p>Its own step rather than the dry run's first phase, because it runs before every execution
 * including real ones. The failure it exists for - a destination column renamed after the profile
 * was written - is not a data problem, and finding it should not cost a pass over the source.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PreflightRes {

    /** True when nothing is a blocker. Warnings do not stop a run. */
    private boolean passed;

    private long blockerCount;

    private long warningCount;

    /** How long the checks themselves took - they dial both databases. */
    private long elapsedMs;

    /** Blockers first, then warnings; within each, in the order the tables run. */
    private List<PreflightCheckRes> checks;

    /**
     * The order tables would run in, once the destination's foreign keys are taken into account.
     * Empty when the graph has a cycle, which is the one case where there is no correct order.
     */
    private List<String> tableOrder;
}
