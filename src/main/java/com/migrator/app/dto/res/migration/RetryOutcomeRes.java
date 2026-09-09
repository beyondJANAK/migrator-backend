package com.migrator.app.dto.res.migration;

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
public class RetryOutcomeRes {

    /** Records tried, including any dependencies swept up in the second pass. */
    private int attempted;

    /** Records that made it this time. */
    private int resolved;

    /** Records that failed again. Their error is now whatever went wrong on this attempt. */
    private int stillFailing;

    private int dependenciesRequeued;

    /** Open records left in the run afterwards, so a large queue can be worked through in pages. */
    private long remaining;
}
