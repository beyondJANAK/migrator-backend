package com.migrator.app.dto.req.history;

import com.migrator.app.core.annotation.ValidEnum;
import com.migrator.app.core.dto.req.SearchFilter;
import com.migrator.app.enums.migration.MigrationStatus;
import com.migrator.app.enums.migration.RunTrigger;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class HistoryFilterReq extends SearchFilter {

    /** null = every project the caller may reach. */
    private Long projectId;

    /** null = runs of any profile. */
    private Long profileId;

    @ValidEnum(enumClass = MigrationStatus.class, nullable = true)
    private String status;

    @ValidEnum(enumClass = RunTrigger.class, nullable = true)
    private String triggerKind;

    /** null = anybody's. Set to a user id to answer "what did they run". */
    private Long startedBy;

    private boolean mineOnly;

    /** Runs that wrote to an environment marked production, which are the ones asked about. */
    private boolean productionOnly;

    public String getTriggerKind() {
        return triggerKind != null ? triggerKind.toUpperCase() : null;
    }

    public String getStatus() {
        return status != null ? status.toUpperCase() : null;
    }
}
