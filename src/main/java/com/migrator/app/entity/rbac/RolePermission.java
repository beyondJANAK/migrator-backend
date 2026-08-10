package com.migrator.app.entity.rbac;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.rbac.PermissionAction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

/** One grant: this role may perform this action on this module. */
@Getter
@Setter
@Builder
@Entity
@Table(name = "role_permissions",
        uniqueConstraints = @UniqueConstraint(name = "uk_role_module_action",
                columnNames = {"role_id", "module_id", "action"}))
@AllArgsConstructor
@NoArgsConstructor
public class RolePermission extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "role_permission_seq_gen", sequenceName = "role_permission_seq", allocationSize = 1)
    @GeneratedValue(generator = "role_permission_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "role_id", nullable = false)
    private Long roleId;

    @Column(name = "module_id", nullable = false)
    private Long moduleId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 20)
    private PermissionAction action;
}
