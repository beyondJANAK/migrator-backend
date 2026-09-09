package com.migrator.app.dto.res.migration;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class DryRunRes {

    private Long profileId;

    private String profileName;

    /** The profile's version at the time, so a report can be matched to the shape it described. */
    private int profileVersion;

    private LocalDateTime ranAt;

    private long elapsedMs;

    /**
     * Always run first. When it does not pass, the tables below are empty: there is no value in
     * reading a million rows against a mapping whose destination column no longer exists.
     */
    private PreflightRes preflight;

    /** How many rows per table were read. Echoed back so the numbers below can be read correctly. */
    private int sampleSize;

    private List<DryRunTableRes> tables;

    private long sampledRows;

    private long validRows;

    private long invalidRows;

    private long warningRows;

    /** Every included table's estimated size added up - what a real run would move. */
    private long estimatedTotalRows;

    private long estimatedTotalMs;

    /** The whole profile's issues, aggregated across tables - the summary the screen leads with. */
    private List<DryRunIssueRes> issues;
}
