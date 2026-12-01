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

@Getter
@Setter
@Builder
@Entity
@Table(name = "profile_table_mappings")
@AllArgsConstructor
@NoArgsConstructor
public class ProfileTableMapping extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "profile_table_mapping_seq_gen", sequenceName = "profile_table_mapping_seq", allocationSize = 1)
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

    @Column(name = "included", nullable = false)
    @Builder.Default
    private boolean included = true;

    @Column(name = "execution_order", nullable = false)
    @Builder.Default
    private int executionOrder = 0;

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

    @Column(name = "reset_sequence", nullable = false)
    @Builder.Default
    private boolean resetSequence = false;

    @Column(name = "logical_entity", length = 100)
    private String logicalEntity;

    @Column(name = "source_business_key", length = 500)
    private String sourceBusinessKey;

    /**
     * Overrides the profile's {@code keyStrategy} for this table. Null means "whatever the profile
     * says", which is the answer for most tables - see {@link KeyStrategy}.
     */
    @Column(name = "key_strategy", length = 30)
    @Enumerated(EnumType.STRING)
    private KeyStrategy keyStrategy;

    /**
     * A boolean SQL predicate narrowing which source rows this mapping reads, written against the
     * source table and its joins - {@code user_type = 'SEEKER'}. Null reads every row.
     *
     * <p>Held as text and pasted into the read, so it is the one place a profile author's SQL
     * reaches the source database directly. That is the same reach the SQL console already gives
     * them; what the validator refuses is anything that could end the statement and start another.
     */
    @Column(name = "filter_condition", length = 1000)
    private String filterCondition;

    /** Which source column supplies the key, for {@link KeyStrategy#FROM_SOURCE_COLUMN} only. */
    @Column(name = "key_source_column", length = 128)
    private String keySourceColumn;

    @Column(name = "detect_duplicate_rows", nullable = false)
    @Builder.Default
    private boolean detectDuplicateRows = false;

    @Column(name = "reconcile_checksum_column", length = 128)
    private String reconcileChecksumColumn;

    @Column(name = "validate_foreign_keys", nullable = false)
    @Builder.Default
    private boolean validateForeignKeys = false;
}
