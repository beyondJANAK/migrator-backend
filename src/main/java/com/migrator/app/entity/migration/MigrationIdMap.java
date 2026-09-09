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
    @SequenceGenerator(name = "migration_id_map_seq_gen", sequenceName = "migration_id_map_seq", allocationSize = 100)
    @GeneratedValue(generator = "migration_id_map_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private Long runId;

    /** The conceptual thing, not the table - {@code customer}. Two sources may both produce it. */
    @Column(name = "logical_entity", nullable = false, length = 100)
    private String logicalEntity;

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
