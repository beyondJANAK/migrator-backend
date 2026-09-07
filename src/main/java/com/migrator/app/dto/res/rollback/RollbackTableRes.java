package com.migrator.app.dto.res.rollback;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One destination table's share of a rollback (slice 16).
 *
 * <p>{@code deleteOrder} is the position this table is deleted in, which is the <b>reverse</b> of
 * the order it was written in. Children before parents, or the first foreign key still pointing at a
 * parent row refuses the delete — the same dependency graph slice 8 uses to write, read backwards.
 * It is shown because a reader checking a destructive operation deserves to see the order it will
 * happen in, not just the set.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RollbackTableRes {

    private String destinationTable;

    /** Rows the identity map holds for this table — exactly what would be deleted. */
    private long rows;

    /** 0 first. The reverse of the run's write order. */
    private int deleteOrder;

    /** True once this table's rows are gone, so a resumed rollback shows what is already done. */
    private boolean cleared;
}
