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

    @Column(name = "display_order", nullable = false)
    @Builder.Default
    private int displayOrder = 0;

    @Column(name = "enabled", nullable = false)
    @Builder.Default
    private boolean enabled = true;

    @Column(name = "production", nullable = false)
    @Builder.Default
    private boolean production = false;
}
