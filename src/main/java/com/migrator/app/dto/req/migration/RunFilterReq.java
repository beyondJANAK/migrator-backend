package com.migrator.app.dto.req.migration;

import com.migrator.app.core.annotation.ValidEnum;
import com.migrator.app.core.dto.req.SearchFilter;
import com.migrator.app.enums.migration.MigrationStatus;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RunFilterReq extends SearchFilter {

    /** null = every status. */
    @ValidEnum(enumClass = MigrationStatus.class, nullable = true)
    private String status;

    /** null = runs of any profile in the project. */
    private Long profileId;
}
