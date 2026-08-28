package com.migrator.app.dto.res.migration;

import com.migrator.app.enums.migration.RunTableStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** One table pairing's progress within a run. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RunTableRes {

    private Long id;

    private Long tableMappingId;

    private String sourceTable;

    private String destinationTable;

    private int runOrder;

    private RunTableStatus status;

    private long estimatedRows;

    private long processedRows;

    private long successRows;

    private long failedRows;

    private long skippedRows;

    /** True once the deferred second pass has run for this table (docs/RELATIONSHIPS.md §4). */
    private boolean deferredDone;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;

    private String errorMessage;
}
