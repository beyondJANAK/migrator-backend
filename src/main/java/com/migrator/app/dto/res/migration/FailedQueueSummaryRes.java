package com.migrator.app.dto.res.migration;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * The header of a run's failed-record queue: how much is left, and how it splits.
 *
 * <p>Read separately from the list rather than folded into its page, because it describes the whole
 * queue while a page describes ten rows of it - and because the counts must not change when someone
 * types in the search box.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class FailedQueueSummaryRes {

    private long open;

    private long resolved;

    private long discarded;

    /**
     * Of the open ones, how many failed only because something they reference failed.
     *
     * <p>The number that decides what a person does next: a queue that is mostly dependencies needs
     * a handful of parents fixed, not a thousand rows read.</p>
     */
    private long blockedByDependency;

    /** The destination tables represented in the queue, for the screen's filter. */
    private List<String> tables;

    /** What the biggest groups of failures have in common - the same shape the run report uses. */
    private List<RunFailureSummaryRes> topFailures;
}
