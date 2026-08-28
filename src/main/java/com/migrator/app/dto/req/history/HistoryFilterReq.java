package com.migrator.app.dto.req.history;

import com.migrator.app.core.dto.req.SearchFilter;
import com.migrator.app.enums.migration.MigrationStatus;
import com.migrator.app.enums.migration.RunTrigger;
import lombok.Getter;
import lombok.Setter;

/**
 * How migration history is narrowed (Project_Requirement.md §17).
 *
 * <p>Inherits {@code fromDate}/{@code toDate} from {@code DateRangeFilter} through
 * {@link SearchFilter}, which is most of what a history screen is asked for - "what ran last
 * Tuesday" is the question, and it is the one a run list scoped to a single profile cannot answer.
 * </p>
 *
 * <p>Every field is nullable and null means "all". The search runs over the profile name and both
 * connection names, which are the three things somebody has in hand when they come looking.</p>
 */
@Getter
@Setter
public class HistoryFilterReq extends SearchFilter {

    /** null = every project the caller may reach. */
    private Long projectId;

    /** null = runs of any profile. */
    private Long profileId;

    private MigrationStatus status;

    private RunTrigger triggerKind;

    /** null = anybody's. Set to a user id to answer "what did they run". */
    private Long startedBy;

    /**
     * "View own migration history" (§1). A flag rather than the caller sending their own id, so the
     * server decides whose history "own" means - a client-supplied id would be a way to read
     * somebody else's by changing one number.
     */
    private boolean mineOnly;

    /** Runs that wrote to an environment marked production, which are the ones asked about. */
    private boolean productionOnly;
}
