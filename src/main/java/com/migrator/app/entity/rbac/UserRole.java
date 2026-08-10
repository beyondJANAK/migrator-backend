package com.migrator.app.entity.rbac;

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
 * Assigns a role to a user, optionally scoped to one project.
 *
 * <p>{@code projectId == null} means a <b>system-level</b> assignment: it grants that role's
 * {@code SYSTEM}-scope module permissions across the app (this is how an administrator gets the
 * Users/Roles screens). A non-null {@code projectId} grants that role's {@code PROJECT}-scope
 * permissions <b>inside that project only</b>, which is what makes a user able to be an admin on
 * one project and read-only on another.</p>
 *
 * <p>No FK to {@code projects} yet - that table arrives in a later slice; the column is a plain id
 * until then.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "user_roles")
@AllArgsConstructor
@NoArgsConstructor
public class UserRole extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "user_role_seq_gen", sequenceName = "user_role_seq", allocationSize = 1)
    @GeneratedValue(generator = "user_role_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "role_id", nullable = false)
    private Long roleId;

    /** null = system-wide assignment; non-null = scoped to that project. */
    @Column(name = "project_id")
    private Long projectId;
}
