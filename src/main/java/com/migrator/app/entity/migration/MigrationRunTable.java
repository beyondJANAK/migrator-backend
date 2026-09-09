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

@Getter
@Setter
@Builder
@Entity
@Table(name = "migration_run_tables")
@AllArgsConstructor
@NoArgsConstructor
public class MigrationRunTable extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "migration_run_table_seq_gen", sequenceName = "migration_run_table_seq", allocationSize = 1)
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

    @Column(name = "last_key", length = 512)
    private String lastKey;

    /** Which source column {@link #lastKey} is a value of, so a resume knows what to compare. */
    @Column(name = "key_column", length = 128)
    private String keyColumn;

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
