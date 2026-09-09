package com.migrator.app.dto.res.rollback;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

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
