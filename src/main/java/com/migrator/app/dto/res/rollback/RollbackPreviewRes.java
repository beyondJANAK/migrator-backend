package com.migrator.app.dto.res.rollback;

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
public class RollbackPreviewRes {

    private Long runId;

    private String profileName;

    private String destinationConnectionName;

    private String destinationEnvironmentName;

    /** Worth a second look before deleting: production is where this matters most. */
    private boolean destinationProduction;

    /** True when every table can be undone exactly. False means nothing will be deleted at all. */
    private boolean eligible;

    private List<RollbackIssueRes> issues;

    /** Reverse write order — the order the delete would happen in. */
    private List<RollbackTableRes> tables;

    /** The total across {@link #tables}, so the dialog can lead with one number. */
    private long totalRows;

    private List<Long> runChain;

    /** Set once the run has been rolled back, so the screen can say so instead of offering it again. */
    private boolean alreadyRolledBack;
}
