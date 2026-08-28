package com.migrator.app.entity.profile;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.profile.DuplicateAction;
import com.migrator.app.enums.profile.KeyStrategy;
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

    // --- cross-table identity (docs/RELATIONSHIPS.md §2, §7) ----------------------------------

    /**
     * What this mapping produces, in data terms rather than storage terms - {@code customer},
     * {@code order}. Mappings that produce the same conceptual thing share the name, even across
     * different source tables or different destination tables, and that is what fan-in and
     * many-to-many resolve against: the physical table name cannot, because two tables feeding one
     * destination have two of them.
     *
     * <p>Optional. A table nothing references and that references nothing needs no entity, and
     * making every mapping declare one would be ceremony on the common case.</p>
     */
    @Column(name = "logical_entity", length = 100)
    private String logicalEntity;

    /**
     * The source columns that identify one instance of {@link #logicalEntity}, comma-separated -
     * {@code order_number}, or {@code student_code, course_code}.
     *
     * <p>This is what survives a key type change, because it is content rather than storage: there
     * is no arithmetic mapping a {@code uuid} onto a {@code bigint}, but {@code order_number} means
     * the same thing on both sides. Every reference to this entity resolves through it.</p>
     */
    @Column(name = "source_business_key", length = 500)
    private String sourceBusinessKey;

    /**
     * Overrides the profile's {@code keyStrategy} for this table. Null means "whatever the profile
     * says", which is the answer for most tables - see {@link KeyStrategy}.
     */
    @Column(name = "key_strategy", length = 30)
    @Enumerated(EnumType.STRING)
    private KeyStrategy keyStrategy;

    /** Which source column supplies the key, for {@link KeyStrategy#FROM_SOURCE_COLUMN} only. */
    @Column(name = "key_source_column", length = 128)
    private String keySourceColumn;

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
    /**
     * A numeric source column whose total is compared across the two databases after a run
     * (platform review §41).
     *
     * <p>Row counts prove that the right <em>number</em> of rows arrived; they cannot tell you the
     * values did. A sum over an amount column can, and it is the case that actually matters - a
     * migration that moved every invoice but truncated the pennies passes a count check and fails
     * an audit.</p>
     *
     * <p>Opt-in per table, and null for most of them. A checksum is only meaningful over a column
     * that is numeric, not null-heavy, and carried across unchanged; asking for one on every table
     * would produce mostly noise and teach people to ignore it.</p>
     */
    @Column(name = "reconcile_checksum_column", length = 128)
    private String reconcileChecksumColumn;

    @Column(name = "validate_foreign_keys", nullable = false)
    @Builder.Default
    private boolean validateForeignKeys = false;
}
