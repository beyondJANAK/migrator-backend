package com.migrator.app.entity.profile;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.profile.TransformationType;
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

/**
 * One step in a column's transformation pipeline (Project_Requirement.md §12).
 *
 * <p>Rows rather than a single column on the mapping, because the real cases compose - trim, then
 * uppercase, then replace - and {@link #sequenceOrder} is the user's stated order, which is part of
 * the configuration: replacing before trimming and trimming before replacing give different
 * answers.</p>
 *
 * <p>Every step reads at most two arguments, carried in the same two generic fields whatever the
 * type. Naming them per type would mean a dozen mostly-null columns; what each means is documented
 * on {@link TransformationType}, and the service validates only the ones the chosen type needs.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "profile_transformations")
@AllArgsConstructor
@NoArgsConstructor
public class ProfileTransformation extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "profile_transformation_seq_gen",
            sequenceName = "profile_transformation_seq", allocationSize = 1)
    @GeneratedValue(generator = "profile_transformation_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "column_mapping_id", nullable = false)
    private Long columnMappingId;

    /** Denormalized so a profile's steps can be cleared in one query. */
    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    @Column(name = "transformation_type", nullable = false, length = 30)
    @Enumerated(EnumType.STRING)
    private TransformationType transformationType;

    /** Position in the pipeline. Each step receives what the previous one produced. */
    @Column(name = "sequence_order", nullable = false)
    @Builder.Default
    private int sequenceOrder = 0;

    /** First argument - see TransformationType for what it means per step. */
    @Column(name = "pattern", length = 500)
    private String pattern;

    /** Second argument. */
    @Column(name = "replacement", length = 500)
    private String replacement;

    /** SpEL for CUSTOM_EXPRESSION, over the source row and {@code #value}. */
    @Column(name = "expression", columnDefinition = "text")
    private String expression;

    /** Turned off without being deleted, so a step can be tried and put back. */
    @Column(name = "enabled", nullable = false)
    @Builder.Default
    private boolean enabled = true;
}
