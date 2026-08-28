package com.migrator.app.dto.req.migration;

import lombok.Getter;
import lombok.Setter;

/** Options for starting a migration (Project_Requirement.md §15). */
@Getter
@Setter
public class StartRunReq {

    /**
     * §23 environment protection - explicit confirmation that this may write to production.
     *
     * <p>A separate acknowledgement rather than an inference from the caller's permissions, and
     * refused rather than defaulted: whoever may run a migration may usually run it anywhere, so
     * permission is not the question. The question is whether they meant this destination, and the
     * answer is recorded on the run against their name.</p>
     */
    private boolean confirmProduction = false;
}
