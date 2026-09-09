package com.migrator.app.dto.res.migration;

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
public class FailedQueueSummaryRes {

    private long open;

    private long resolved;

    private long discarded;

    private long blockedByDependency;

    /** The destination tables represented in the queue, for the screen's filter. */
    private List<String> tables;

    /** What the biggest groups of failures have in common - the same shape the run report uses. */
    private List<RunFailureSummaryRes> topFailures;
}
