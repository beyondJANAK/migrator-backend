package com.migrator.app.entity.migration;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.migration.FailedRecordStatus;
import com.migrator.app.enums.migration.FailureKind;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@Entity
@Table(name = "migration_failed_records",
        indexes = {
                @Index(name = "idx_failed_run", columnList = "run_id"),
                @Index(name = "idx_failed_run_status", columnList = "run_id, status")
        })
@AllArgsConstructor
@NoArgsConstructor
public class MigrationFailedRecord extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "migration_failed_record_seq_gen", sequenceName = "migration_failed_record_seq")
    @GeneratedValue(generator = "migration_failed_record_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private Long runId;

    @Column(name = "run_table_id")
    private Long runTableId;

    @Column(name = "table_mapping_id", nullable = false)
    private Long tableMappingId;

    @Column(name = "source_table", nullable = false, length = 128)
    private String sourceTable;

    @Column(name = "destination_table", nullable = false, length = 128)
    private String destinationTable;

    /** The source row's key, so a person can find the row in the source and look at it. */
    @Column(name = "source_reference", length = 512)
    private String sourceReference;

    /** The source row as read, JSON. What a retry re-runs the mapping over. */
    @Column(name = "source_payload", columnDefinition = "text")
    private String sourcePayload;

    /**
     * The row as it would have been written, JSON. Null when the failure happened before the row
     * was fully composed - which is itself informative, and different from an empty object.
     */
    @Column(name = "transformed_payload", columnDefinition = "text")
    private String transformedPayload;

    @Column(name = "error_category", nullable = false, length = 25)
    @Enumerated(EnumType.STRING)
    private MigrationErrorCategory errorCategory;

    @Column(name = "error_column", length = 128)
    private String errorColumn;

    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;

    /** The database's own code where there was one - a Postgres SQLSTATE. */
    @Column(name = "error_code", length = 20)
    private String errorCode;

    @Column(name = "failure_kind", nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private FailureKind failureKind = FailureKind.PRIMARY;

    @Column(name = "status", nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private FailedRecordStatus status = FailedRecordStatus.OPEN;

    @Column(name = "retry_count", nullable = false)
    @Builder.Default
    private int retryCount = 0;

    @Column(name = "corrected_payload", columnDefinition = "text")
    private String correctedPayload;

    @Column(name = "corrected_at")
    private LocalDateTime correctedAt;

    @Column(name = "corrected_by")
    private Long correctedBy;

    @Column(name = "last_retry_at")
    private LocalDateTime lastRetryAt;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    /** The key the row finally got in the destination, once a retry wrote it. */
    @Column(name = "destination_key", length = 512)
    private String destinationKey;

    /** Why someone abandoned it. Required when discarding, so the queue never shrinks silently. */
    @Column(name = "discard_reason", length = 500)
    private String discardReason;
}
