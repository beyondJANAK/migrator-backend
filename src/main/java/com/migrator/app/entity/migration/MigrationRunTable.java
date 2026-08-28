package com.migrator.app.entity.migration;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.migration.RunTableStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * One table pairing within one run - the progress row, and the checkpoint.
 *
 * <p>{@link #lastKey} is what makes a resume exact rather than approximate. It holds the primary
 * key of the last row committed, and the reader continues from strictly after it. That is keyset
 * pagination, and it is the platform review's §17 requirement for a reason: {@code OFFSET 50000}
 * makes the database walk fifty thousand rows it has already returned, so a large table gets slower
 * the further into it a run gets, and any concurrent write to the source silently shifts the window
 * and skips rows.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "migration_run_tables")
@AllArgsConstructor
@NoArgsConstructor
public class MigrationRunTable extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "migration_run_table_seq_gen",
            sequenceName = "migration_run_table_seq", allocationSize = 1)
    @GeneratedValue(generator = "migration_run_table_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private Long runId;

    /** The profile's table mapping. Kept as an id and as names, since the profile may change later. */
    @Column(name = "table_mapping_id", nullable = false)
    private Long tableMappingId;

    @Column(name = "source_table", nullable = false, length = 128)
    private String sourceTable;

    @Column(name = "destination_table", nullable = false, length = 128)
    private String destinationTable;

    /** Position in the resolved order - foreign keys first, not the order the profile listed. */
    @Column(name = "run_order", nullable = false)
    @Builder.Default
    private int runOrder = 0;

    @Column(name = "status", nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private RunTableStatus status = RunTableStatus.PENDING;

    @Column(name = "estimated_rows", nullable = false)
    @Builder.Default
    private long estimatedRows = 0;

    @Column(name = "processed_rows", nullable = false)
    @Builder.Default
    private long processedRows = 0;

    @Column(name = "success_rows", nullable = false)
    @Builder.Default
    private long successRows = 0;

    @Column(name = "failed_rows", nullable = false)
    @Builder.Default
    private long failedRows = 0;

    @Column(name = "skipped_rows", nullable = false)
    @Builder.Default
    private long skippedRows = 0;

    /**
     * The source key of the last row committed, as text. Null before the first batch.
     *
     * <p>Text rather than a typed column because the source's key may be a {@code bigint}, a
     * {@code uuid} or a natural string, and the run cannot know which until it reads the schema.
     * The reader casts it back against the column's real type.</p>
     */
    @Column(name = "last_key", length = 512)
    private String lastKey;

    /** Which source column {@link #lastKey} is a value of, so a resume knows what to compare. */
    @Column(name = "key_column", length = 128)
    private String keyColumn;

    /**
     * True once the deferred second pass has run for this table (docs/RELATIONSHIPS.md §4). Kept
     * per table so a resume does not repeat a pass that already completed.
     */
    @Column(name = "deferred_done", nullable = false)
    @Builder.Default
    private boolean deferredDone = false;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;
}
