package com.migrator.app.dto.req.migration;

import com.migrator.app.core.dto.req.SearchFilter;
import com.migrator.app.enums.migration.MigrationStatus;
import lombok.Getter;
import lombok.Setter;

/**
 * List filter for a project's migration runs.
 *
 * <p>The full history screen is slice 10; this is what the launcher lists so someone can see what
 * is running now and what ran recently.</p>
 */
@Getter
@Setter
public class RunFilterReq extends SearchFilter {

    /** null = every status. */
    private MigrationStatus status;

    /** null = runs of any profile in the project. */
    private Long profileId;
}
