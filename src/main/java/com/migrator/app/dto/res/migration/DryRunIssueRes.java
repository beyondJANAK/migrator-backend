package com.migrator.app.dto.res.migration;

import com.migrator.app.enums.migration.IssueSeverity;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One kind of problem found while running the mapping over real rows, with how often it happened.
 *
 * <p>Aggregated rather than listed per row on purpose. A dry run over a large table produces the
 * same five problems thousands of times, and a list of thousands of failures is not a report - it
 * is the same sentence repeated until nobody reads it. The count is the useful number, the example
 * is what makes it concrete, and slice 9's failed-record screen is where individual rows belong.</p>
 */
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
