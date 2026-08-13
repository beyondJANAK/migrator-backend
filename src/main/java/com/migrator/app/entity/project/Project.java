package com.migrator.app.entity.project;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.project.ProjectStatus;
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
 * The top-level container every migration belongs to (Project_Requirement.md §2). Environments,
 * connections, migration profiles, jobs and reports all hang off a project in later slices.
 *
 * <p>Membership is not a column here: a user belongs to a project by holding a role in it, which
 * is a row in {@code user_roles} with this project's id. That keeps "who is on the project" and
 * "what may they do there" one fact rather than two that can disagree.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "projects")
@AllArgsConstructor
@NoArgsConstructor
public class Project extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "project_seq_gen", sequenceName = "project_seq", allocationSize = 1)
    @GeneratedValue(generator = "project_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    /** Stable identifier, set once at create - see the note on {@code Role.code}. */
    @Column(name = "code", unique = true, nullable = false, length = 60)
    private String code;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private ProjectStatus status = ProjectStatus.ACTIVE;

    // --- project settings: defaults every migration run in this project starts from ---

    /** Rows written per batch by the migration engine unless a run overrides it. */
    @Column(name = "batch_size", nullable = false)
    @Builder.Default
    private int batchSize = 1000;

    /** true aborts a run on the first failed row; false records it and carries on. */
    @Column(name = "stop_on_error", nullable = false)
    @Builder.Default
    private boolean stopOnError = false;
}
