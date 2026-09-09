package com.migrator.app.dto.req.migration;

import com.migrator.app.core.annotation.ValidEnum;
import com.migrator.app.core.dto.req.SearchFilter;
import com.migrator.app.enums.migration.FailedRecordStatus;
import com.migrator.app.enums.migration.FailureKind;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class FailedRecordFilterReq extends SearchFilter {

    /** null = open, resolved and discarded together. */
    @ValidEnum(enumClass = FailedRecordStatus.class, nullable = true)
    private String status;

    /** null = both kinds; DEPENDENCY alone is how someone finds what a parent is holding up. */
    @ValidEnum(enumClass = FailureKind.class, nullable = true)
    private String failureKind;

    @ValidEnum(enumClass = MigrationErrorCategory.class, nullable = true)
    private String errorCategory;

    private String destinationTable;

    public String getStatus() {
        return status != null ? status.strip() : "";
    }

    public String getFailureKind() {
        return failureKind != null ? failureKind.strip() : "";
    }

    public String getErrorCategory() {
        return errorCategory != null ? errorCategory.strip() : "";
    }

    public String getDestinationTable() {
        return destinationTable != null ? destinationTable.strip() : "";
    }
}
