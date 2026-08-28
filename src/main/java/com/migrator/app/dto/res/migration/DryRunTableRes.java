package com.migrator.app.dto.res.migration;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/** What a dry run found in one table pairing (Project_Requirement.md §14). */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class DryRunTableRes {

    private Long tableMappingId;

    private String sourceTable;

    private String destinationTable;

    /** Position in the resolved run order, 1-based. */
    private int runsAt;

    /** The whole table, from the planner's statistics - not counted, which would cost a scan. */
    private long estimatedRows;

    /** How many rows were actually read and put through the mapping. */
    private long sampledRows;

    private long validRows;

    private long invalidRows;

    /** Rows that would migrate, but with something worth reading first. */
    private long warningRows;

    /** Time to process the sample. The extrapolation to the whole table lives on the totals. */
    private long elapsedMs;

    /** Null when the table could not be read at all - {@link #readError} says why. */
    private String readError;

    private List<DryRunIssueRes> issues;
}
