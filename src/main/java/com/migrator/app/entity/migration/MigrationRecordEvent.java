package com.migrator.app.entity.migration;

import com.migrator.app.core.base.entity.AuditEntity;
import com.migrator.app.enums.migration.RecordEventType;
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

@Getter
@Setter
@Builder
@Entity
@Table(name = "migration_record_events",
        indexes = @Index(name = "idx_record_event_record", columnList = "failed_record_id"))
@AllArgsConstructor
@NoArgsConstructor
public class MigrationRecordEvent extends AuditEntity {

    @Id
    @SequenceGenerator(name = "migration_record_event_seq_gen", sequenceName = "migration_record_event_seq", allocationSize = 50)
    @GeneratedValue(generator = "migration_record_event_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "failed_record_id", nullable = false)
    private Long failedRecordId;

    /** Denormalised so a project's whole history can be cleared without joining to the record. */
    @Column(name = "run_id", nullable = false)
    private Long runId;

    @Column(name = "event_type", nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    private RecordEventType eventType;

    /** What a person would want to read: the note they left, or the error the retry hit. */
    @Column(name = "detail", columnDefinition = "text")
    private String detail;

    /** The corrected payload as it stood after this event, JSON. Null where nothing changed. */
    @Column(name = "payload", columnDefinition = "text")
    private String payload;
}
