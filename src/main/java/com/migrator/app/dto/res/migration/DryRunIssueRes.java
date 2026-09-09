package com.migrator.app.dto.res.migration;

import com.migrator.app.enums.migration.IssueSeverity;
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
public class DryRunIssueRes {

    private MigrationErrorCategory category;

    private IssueSeverity severity;

    /** Null when the problem is about the row rather than one of its columns. */
    private String columnName;

    private String message;

    /** How many of the sampled rows hit this. */
    private long occurrences;

    /** One value that caused it, truncated. Null when the cause was the absence of a value. */
    private String sampleValue;
}
