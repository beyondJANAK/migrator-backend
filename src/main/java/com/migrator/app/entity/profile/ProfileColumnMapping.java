package com.migrator.app.entity.profile;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.profile.ColumnMappingType;
import com.migrator.app.enums.profile.ResolvePhase;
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
@Table(name = "profile_column_mappings")
@AllArgsConstructor
@NoArgsConstructor
public class ProfileColumnMapping extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "profile_column_mapping_seq_gen", sequenceName = "profile_column_mapping_seq", allocationSize = 1)
    @GeneratedValue(generator = "profile_column_mapping_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "table_mapping_id", nullable = false)
    private Long tableMappingId;

    /** Denormalized from the parent so a profile's columns can be counted and cleared in one query. */
    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    @Column(name = "destination_column", nullable = false, length = 128)
    private String destinationColumn;

    /** Captured from introspection when the mapping was made; informational, refreshed on re-map. */
    @Column(name = "destination_data_type", length = 64)
    private String destinationDataType;

    /** Null for CONSTANT, MERGE and EXPRESSION - those name their sources elsewhere or not at all. */
    @Column(name = "source_column", length = 128)
    private String sourceColumn;

    @Column(name = "source_data_type", length = 64)
    private String sourceDataType;

    @Column(name = "mapping_type", nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private ColumnMappingType mappingType = ColumnMappingType.DIRECT;

    @Column(name = "included", nullable = false)
    @Builder.Default
    private boolean included = true;

    @Column(name = "constant_value", columnDefinition = "text")
    private String constantValue;

    /** MERGE: the source columns to join, comma-separated in the order they are joined. */
    @Column(name = "source_columns", length = 1000)
    private String sourceColumns;

    /** The string joining a MERGE, or the delimiter cutting a SPLIT. */
    @Column(name = "separator", length = 20)
    private String separator;

    /** SPLIT: which part to take, zero-based. A part that is not there yields null. */
    @Column(name = "split_index")
    private Integer splitIndex;

    @Column(name = "expression", columnDefinition = "text")
    private String expression;

    @Column(name = "default_value", columnDefinition = "text")
    private String defaultValue;

    /** Treats an empty or whitespace-only source value as null, so the default applies to it too. */
    @Column(name = "blank_as_null", nullable = false)
    @Builder.Default
    private boolean blankAsNull = false;

    /** From destination introspection: a non-nullable column with no mapping is a real problem. */
    @Column(name = "destination_nullable", nullable = false)
    @Builder.Default
    private boolean destinationNullable = true;

    @Column(name = "destination_primary_key", nullable = false)
    @Builder.Default
    private boolean destinationPrimaryKey = false;

    @Column(name = "resolve_phase", nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private ResolvePhase resolvePhase = ResolvePhase.IMMEDIATE;

    /** Destination column order, so the editor lists columns the way the table declares them. */
    @Column(name = "ordinal_position", nullable = false)
    @Builder.Default
    private int ordinalPosition = 0;
}
