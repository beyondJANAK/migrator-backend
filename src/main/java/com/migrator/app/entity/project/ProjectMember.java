package com.migrator.app.entity.project;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
 * Assigns a user to a project, and to the environments inside it they may work in
 * (Project_Requirement.md §2 "Assign users", §3 "Assign user permissions").
 *
 * <p>Membership answers <b>where</b>, never <b>what</b>. What a user may do is decided entirely by
 * their roles, which are app-wide and edited on the Roles screen; a project only decides which
 * projects and environments those permissions are allowed to reach. Keeping the two apart means a
 * permission is defined once instead of being re-stated per project.</p>
 *
 * <p>One row per environment the member is assigned to. A row with a null {@link #environmentId}
 * covers the <b>whole project</b> - every environment, including ones created later - and is
 * stored instead of, not alongside, the per-environment rows.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "project_members")
@AllArgsConstructor
@NoArgsConstructor
public class ProjectMember extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "project_member_seq_gen", sequenceName = "project_member_seq", allocationSize = 1)
    @GeneratedValue(generator = "project_member_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** null = every environment in the project. */
    @Column(name = "environment_id")
    private Long environmentId;
}
