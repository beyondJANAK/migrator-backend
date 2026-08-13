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
 * Assigns an app-wide role to a user.
 *
 * <p>A role says what someone <b>is</b> across the whole installation - an administrator, an
 * auditor - and its grants apply everywhere: SYSTEM-scope modules gate the app-level screens, and
 * PROJECT-scope modules apply inside every project. That is what lets one administrator administer
 * all projects without being enrolled in each by hand.</p>
 *
 * <p>Project membership is <b>not</b> expressed here, and neither are per-project permissions. A
 * role says what someone may do; {@link com.migrator.app.entity.project.ProjectMember} says which
 * projects and environments that applies in. Keeping them apart means a permission is defined once
 * rather than restated for every project.</p>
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
}
