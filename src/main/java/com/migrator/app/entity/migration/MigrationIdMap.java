package com.migrator.app.entity.migration;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

/**
 * What key the destination gave each migrated entity (docs/RELATIONSHIPS.md §3).
 *
 * <p>Written as rows are inserted: capture whatever key came back, record it against the business
 * key. Any later mapping needing a foreign key to that entity reads it here. <b>Types stop
 * mattering</b>, because the destination key is stored as text with its declared type beside it and
 * cast on write - {@code uuid} to {@code bigserial}, {@code bigint} to {@code uuid}, composite
 * natural key to surrogate, all one mechanism.</p>
 *
 * <p>It is also the idempotency ledger (platform review §19), and that is the more important of its
 * two jobs. Before writing an entity the engine asks whether this business key is already here; if
 * it is, the row was written by an earlier attempt and is skipped. That is what makes a resumed run
 * safe to overlap with what it already did - and it is why the note in RELATIONSHIPS about dropping
 * the map to save space applies only <em>after</em> a run succeeds, never during one.</p>
 *
 * <p>Deliberately not an {@code AuditActiveEntity}. There may be ten million of these per run;
 * four audit columns and a soft-delete flag on each would be forty million values recording that
 * nobody has ever edited a hash. They live and die with their run.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "migration_id_map",
        indexes = {
                // Every read is "what key did this business key get" - the whole point of the
                // table - so this index is not an optimisation, it is the access path.
                @Index(name = "idx_id_map_lookup",
                        columnList = "run_id, logical_entity, business_key_hash"),
                @Index(name = "idx_id_map_run", columnList = "run_id")
        })
@AllArgsConstructor
@NoArgsConstructor
public class MigrationIdMap {

    @Id
    @SequenceGenerator(name = "migration_id_map_seq_gen", sequenceName = "migration_id_map_seq",
            allocationSize = 100)
    @GeneratedValue(generator = "migration_id_map_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private Long runId;

    /** The conceptual thing, not the table - {@code customer}. Two sources may both produce it. */
    @Column(name = "logical_entity", nullable = false, length = 100)
    private String logicalEntity;

    /**
     * A hash of the business key tuple, which is what is actually matched on.
     *
     * <p>Indexed instead of the text because a business key can be long - several columns joined -
     * and a fixed-width hash keeps the index small enough to stay in memory over millions of rows.
     * The text is kept alongside for collisions and for reading the table by hand.</p>
     */
    @Column(name = "business_key_hash", nullable = false, length = 64)
    private String businessKeyHash;

    @Column(name = "business_key_text", nullable = false, length = 1000)
    private String businessKeyText;

    @Column(name = "destination_table", nullable = false, length = 128)
    private String destinationTable;

    /**
     * The key the destination assigned, as text - or as a JSON array when the destination's key is
     * composite, which is exactly why this is not a typed column.
     */
    @Column(name = "destination_key", nullable = false, length = 512)
    private String destinationKey;

    /** The destination column's declared type, so the value is cast back correctly on write. */
    @Column(name = "destination_key_type", length = 64)
    private String destinationKeyType;
}
