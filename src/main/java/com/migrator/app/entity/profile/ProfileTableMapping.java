package com.migrator.app.entity.profile;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.profile.DuplicateAction;
import com.migrator.app.enums.profile.WriteMode;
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
import org.hibernate.annotations.ColumnDefault;

/**
 * One source table paired with one destination table (Project_Requirement.md §8).
 *
 * <p>{@link #included} is what makes §8's "Ignore Tables" and "Include Only Selected Tables" the
 * same control seen from two sides: a mapping that exists but is excluded keeps its column work
 * intact while being skipped by a run, which is what someone migrating in stages actually wants.
 * Deleting the row instead would throw away every column mapping under it.</p>
 *
 * <p>{@link #executionOrder} is the user's stated order. Slice 8's {@code TableOrderResolver} will
 * reorder by foreign-key dependency at run time, since a hand-kept order goes stale the moment the
 * schema changes - but an explicit order is still worth storing as the tie-break and as the
 * override for schemas whose constraints are not declared.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "profile_table_mappings")
@AllArgsConstructor
@NoArgsConstructor
public class ProfileTableMapping extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "profile_table_mapping_seq_gen",
            sequenceName = "profile_table_mapping_seq", allocationSize = 1)
    @GeneratedValue(generator = "profile_table_mapping_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    @Column(name = "source_schema", length = 128)
    private String sourceSchema;

    @Column(name = "source_table", nullable = false, length = 128)
    private String sourceTable;

    @Column(name = "destination_schema", length = 128)
    private String destinationSchema;

    @Column(name = "destination_table", nullable = false, length = 128)
    private String destinationTable;

    /** §8 "Ignore Tables" - excluded from runs without losing the column mappings beneath it. */
    @Column(name = "included", nullable = false)
    @Builder.Default
    private boolean included = true;

    @Column(name = "execution_order", nullable = false)
    @Builder.Default
    private int executionOrder = 0;

    // --- primary key handling (Project_Requirement.md §10) -----------------------------------

    /** How rows reach the destination: plain insert, insert with the source's ids, update, upsert. */
    @Column(name = "write_mode", nullable = false, length = 25)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private WriteMode writeMode = WriteMode.INSERT;

    /**
     * Destination columns that identify an existing row, comma-separated. Required by UPDATE and
     * UPSERT - without them there is no answer to "which row is this one", and guessing at the
     * primary key would silently update the wrong rows in any table keyed on something else.
     */
    @Column(name = "key_columns", length = 500)
    private String keyColumns;

    /** What an insert does when the key is already there. Ignored by UPDATE and UPSERT. */
    @Column(name = "duplicate_action", nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private DuplicateAction duplicateAction = DuplicateAction.FAIL;

    /**
     * §10 "Sequence handling". A serial column's sequence does not advance when a value is supplied
     * explicitly, so after an insert-with-ids the next ordinary insert collides with a migrated
     * row. Setting this resynchronises the sequence to the highest key once the table is done.
     */
    @Column(name = "reset_sequence", nullable = false)
    @Builder.Default
    private boolean resetSequence = false;

    // --- table-scoped validation (§13) --------------------------------------------------------

    /**
     * §13 "Duplicate rows" - two source rows sharing the same key columns within one run. Distinct
     * from {@link #duplicateAction}, which is about colliding with what is already in the
     * destination; this catches the source contradicting itself.
     */
    @Column(name = "detect_duplicate_rows", nullable = false)
    @Builder.Default
    private boolean detectDuplicateRows = false;

    /** §13 "Foreign keys" - check the destination's declared constraints before writing a row. */
    @Column(name = "validate_foreign_keys", nullable = false)
    @Builder.Default
    private boolean validateForeignKeys = false;
}
