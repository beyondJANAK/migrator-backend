package com.migrator.app.dto.res.migration;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

/**
 * A migration run that reads everything and writes nothing (Project_Requirement.md §14).
 *
 * <p>Not persisted. A dry run is a question asked about a profile as it stands right now, and its
 * answer stops being true the moment the profile or either schema changes - so storing it would
 * create a record that looks authoritative and quietly goes stale. The run history in slice 10 is
 * about executions, which are events that really happened.</p>
 *
 * <p><b>Sampled, and it says so.</b> A dry run over ten million rows inside one HTTP request is not
 * a feature, so a bounded number of rows per table is read and the rest is extrapolated. Every
 * count here is of what was actually examined, and {@link #estimatedTotalRows} is kept separate
 * from {@link #sampledRows} precisely so the screen can never present a sample as a census.</p>
 */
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

    // --- totals, over the sample --------------------------------------------------------------

    private long sampledRows;

    private long validRows;

    private long invalidRows;

    private long warningRows;

    /** Every included table's estimated size added up - what a real run would move. */
    private long estimatedTotalRows;

    /**
     * §14 "Estimated Time" - the sample's rate applied to {@link #estimatedTotalRows}, and honestly
     * an order of magnitude rather than a forecast: it excludes the writes, which is most of a real
     * run's work. Presented as such rather than omitted, because "will this take a minute or a
     * weekend" is a real question and a wrong-by-half answer beats no answer.
     */
    private long estimatedTotalMs;

    /** The whole profile's issues, aggregated across tables - the summary the screen leads with. */
    private List<DryRunIssueRes> issues;
}
