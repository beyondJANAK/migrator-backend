package com.migrator.app.dto.res.report;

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
public class RetryReportRes {

    private ReportMetaRes meta;

    private long totalFailures;

    private long corrected;

    private long retryAttempts;

    private long resolved;

    private long stillOpen;

    private long discarded;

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
