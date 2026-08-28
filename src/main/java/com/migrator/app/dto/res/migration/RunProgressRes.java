package com.migrator.app.dto.res.migration;

import com.migrator.app.enums.migration.MigrationStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One live progress frame, pushed to {@code /topic/migrations/{runId}}.
 *
 * <p>Deliberately small. It goes out several times a second for the length of a run, and every
 * field on it is one the progress bar actually reads - the full run, with its per-table breakdown,
 * is a separate fetch made when someone opens the screen rather than something re-sent continuously.</p>
 */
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
