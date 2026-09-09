package com.migrator.app.dto.res.migration;

import com.migrator.app.enums.migration.MigrationStatus;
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
public class RunProgressRes {

    private Long runId;

    private MigrationStatus status;

    /** What is being written right now, for the status line under the bar. */
    private String currentTable;

    /** The progress bar's denominator - estimated, so it can be exceeded; the screen clamps. */
    private long totalRows;

    private long processedRows;

    private long successRows;

    private long failedRows;

    private long skippedRows;
}
