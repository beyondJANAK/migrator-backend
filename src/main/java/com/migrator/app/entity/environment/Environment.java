package com.migrator.app.entity.environment;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One environment inside a project (Project_Requirement.md §3). Names are deliberately not a fixed
 * enum - Development / QA / UAT / Staging / Production are examples, not the allowed set, so a
 * project can model whatever pipeline it actually has.
 *
 * <p>An environment is the unit connections belong to (§4) and the unit project access can be
 * narrowed to: a user may be given permissions across the whole project, or only inside one
 * environment - which is how "this person may run migrations in QA but only look at Production"
 * is expressed.</p>
 *
 * <p>{@link #enabled} is separate from the inherited {@code isActive} soft-delete flag on purpose.
 * Disabling is a reversible operational state ("nobody works here right now"), deleting removes
 * the environment from the project; collapsing the two would make a disabled environment
 * indistinguishable from a deleted one.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "environments",
        uniqueConstraints = @UniqueConstraint(name = "uk_environment_project_code",
                columnNames = {"project_id", "code"}))
@AllArgsConstructor
@NoArgsConstructor
public class Environment extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "environment_seq_gen", sequenceName = "environment_seq", allocationSize = 1)
    @GeneratedValue(generator = "environment_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    /**
     * Owning project. A plain id rather than a mapped association: environments are always loaded
     * for a known project, so the reference would only ever add a join nobody reads.
     */
    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** Stable identifier, unique within the project and immutable after create. */
    @Column(name = "code", nullable = false, length = 60)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    /** Sort position in the project's environment list (§3, "Change display order"). */
    @Column(name = "display_order", nullable = false)
    @Builder.Default
    private int displayOrder = 0;

    /** §3 "Enable / Disable Environment" - reversible, and not a delete. */
    @Column(name = "enabled", nullable = false)
    @Builder.Default
    private boolean enabled = true;

    @Column(name = "production", nullable = false)
    @Builder.Default
    private boolean production = false;
}
