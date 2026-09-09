package com.migrator.app.dto.res.rollback;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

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
