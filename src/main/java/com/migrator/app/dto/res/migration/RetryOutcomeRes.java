package com.migrator.app.dto.res.migration;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * What one retry did (Project_Requirement.md §16).
 *
 * <p>Reported as counts rather than as a per-record list. A retry of a thousand records has a
 * thousand outcomes and none of them is read one at a time - the records themselves carry their own
 * new state, and the screen re-reads them. What a person needs back immediately is whether it
 * helped.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RetryOutcomeRes {

    /** Records tried, including any dependencies swept up in the second pass. */
    private int attempted;

    /** Records that made it this time. */
    private int resolved;

    /** Records that failed again. Their error is now whatever went wrong on this attempt. */
    private int stillFailing;

    /**
     * Dependency failures that came unblocked because something in the first pass succeeded.
     *
     * <p>Called out separately because it is the number that explains a surprise: someone retries
     * one customer and four hundred orders resolve, which is right, and is alarming without a name
     * on it.</p>
     */
    private int dependenciesRequeued;

    /** Open records left in the run afterwards, so a large queue can be worked through in pages. */
    private long remaining;
}
