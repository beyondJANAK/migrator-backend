package com.migrator.app.dto.res.migration;

import com.migrator.app.enums.migration.MigrationErrorCategory;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One kind of failure in a run, with how many records hit it.
 *
 * <p>The same shape the dry run reports, and for the same reason: a run that failed four thousand
 * records failed them in a handful of ways, and the ways are what a person acts on. The individual
 * records are slice 9's screen.</p>
 */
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
