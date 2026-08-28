package com.migrator.app.dto.res.migration;

import com.migrator.app.enums.migration.FailedRecordStatus;
import com.migrator.app.enums.migration.FailureKind;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

/**
 * One record that did not migrate (Project_Requirement.md §16).
 *
 * <p>The list read and the detail read return the same type, with the heavy fields filled only on
 * the detail. Payloads are the largest thing in the table and nothing in a list renders them;
 * selecting them per row would make paging through a failed queue proportional to the size of the
 * rows rather than to how many are shown.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class FailedRecordRes {

    private Long id;

    private Long runId;

    private Long tableMappingId;

    private String sourceTable;

    private String destinationTable;

    /** The source row's key, so the row can be found in the source and looked at. */
    private String sourceReference;

    private MigrationErrorCategory errorCategory;

    private String errorColumn;

    private String errorMessage;

    private String errorCode;

    private FailureKind failureKind;

    private FailedRecordStatus status;

    private int retryCount;

    private boolean corrected;

    private LocalDateTime lastRetryAt;

    private LocalDateTime resolvedAt;

    private String destinationKey;

    private String discardReason;

    private LocalDateTime failedAt;

    // --- the detail read only ---------------------------------------------------------------

    /** The source row as read, JSON. */
    private String sourcePayload;

    /** The source row as a person edited it, JSON. Null until somebody corrects the record. */
    private String correctedPayload;

    /** How far the row got before it was rejected, JSON. Null where it failed on the first column. */
    private String transformedPayload;

    private List<RecordEventRes> events;
}
