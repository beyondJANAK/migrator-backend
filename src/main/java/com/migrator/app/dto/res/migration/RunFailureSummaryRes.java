package com.migrator.app.dto.res.migration;

import com.migrator.app.enums.migration.MigrationErrorCategory;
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
public class RunFailureSummaryRes {

    private MigrationErrorCategory category;

    private String columnName;

    private String message;

    private long occurrences;
}
