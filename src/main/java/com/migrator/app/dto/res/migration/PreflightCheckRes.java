package com.migrator.app.dto.res.migration;

import com.migrator.app.enums.migration.IssueSeverity;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import com.migrator.app.enums.migration.PreflightCheck;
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
public class PreflightCheckRes {

    private PreflightCheck check;

    /** {@link PreflightCheck#getTitle()}, sent so the screen need not carry a second copy of it. */
    private String title;

    private MigrationErrorCategory category;

    private IssueSeverity severity;

    /** The specifics, in the words the screen shows. */
    private String detail;

    /** Null for a profile-wide finding. */
    private Long tableMappingId;

    private String sourceTable;

    private String destinationTable;

    /** Null unless the finding is about one column. */
    private String columnName;
}
