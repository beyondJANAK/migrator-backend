package com.migrator.app.dto.res.rollback;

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
public class RollbackIssueRes {

    /** The {@code RollbackBlocker} name, so the client can group or icon without parsing words. */
    private String code;

    /** The destination table this applies to, or null for a whole-run problem. */
    private String destinationTable;

    private String message;
}
