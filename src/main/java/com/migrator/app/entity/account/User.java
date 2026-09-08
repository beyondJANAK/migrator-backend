package com.migrator.app.entity.account;

import com.fasterxml.jackson.annotation.JsonIgnore;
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
 * Project_Requirement.md §1 (User Management). Full CRUD/activate-deactivate/reset-password is a
 * later slice.
 *
 * <p>Deliberately carries no role column: roles are dynamic and per-project, held in
 * {@code user_roles} ({@link com.migrator.app.entity.rbac.UserRole}), so a user can be an
 * administrator on one project and read-only on another.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "users")
@AllArgsConstructor
@NoArgsConstructor
public class User extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "user_seq_gen", sequenceName = "user_seq", allocationSize = 1)
    @GeneratedValue(generator = "user_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "username", unique = true, nullable = false, length = 100)
    private String username;

    @Column(name = "email", unique = true, nullable = false, length = 150)
    private String email;

    @Column(name = "session_version", nullable = false, columnDefinition = "bigint default 0")
    private long sessionVersion;

    @JsonIgnore
    @Column(name = "password_hash", nullable = false)
    private String passwordHash;
}
