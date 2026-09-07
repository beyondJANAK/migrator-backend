package com.migrator.app.dto.res.rollback;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One reason a run cannot be rolled back (slice 16).
 *
 * <p>Carries the table where that applies, when it is a per-table problem. A screen that said only
 * "this run cannot be rolled back" would leave somebody with nothing to do about it; naming the
 * mapping turns a refusal into a instruction.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RollbackIssueRes {

    /** The {@code RollbackBlocker} name, so the client can group or icon without parsing words. */
    private String code;

    /** The destination table this applies to, or null for a whole-run problem. */
    private String destinationTable;

    private String message;
}
