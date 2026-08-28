package com.migrator.app.dto.res.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

/**
 * §18 "Retry Report" — what was corrected and retried after the run, and by whom.
 *
 * <p>This is the audit half of slice 9. The failed-record queue shows the current state; this shows
 * how it got there — who changed which values, how many attempts each record took, and what was
 * abandoned rather than fixed. On a migration that is the question asked long afterwards, when the
 * source system is off and the only account of a row's value is the one kept here.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RetryReportRes {

    private ReportMetaRes meta;

    private long totalFailures;

    private long corrected;

    private long retryAttempts;

    private long resolved;

    private long stillOpen;

    private long discarded;

    /**
     * Records that took more than one attempt.
     *
     * <p>Worth its own number: a queue cleared in one pass and a queue that took four are the same
     * "resolved" count and very different stories about the mapping.</p>
     */
    private long neededMultipleAttempts;

    /** Who did the work, and how much of it. */
    private List<ActorRes> byActor;

    /** What was abandoned, with the reason given at the time. */
    private List<DiscardRes> discards;

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class ActorRes {

        private String actorName;

        private long corrections;

        private long retries;

        private long resolutions;

        private long discards;

        private LocalDateTime lastActionAt;
    }

    /** One reason somebody gave for discarding, and how many records carry it. */
    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class DiscardRes {

        private String reason;

        private long records;

        private String destinationTable;
    }
}
