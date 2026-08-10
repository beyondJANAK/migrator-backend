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
 * A dynamic, admin-managed role (Project_Requirement.md §1). Roles are rows, not an enum - what a
 * role can do is defined entirely by its {@link RolePermission} grants.
 *
 * <p>{@link #code} is the stable identifier code refers to (seeders, lookups, anything that must
 * survive a rename); {@link #name} is display text an admin may freely edit.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "roles")
@AllArgsConstructor
@NoArgsConstructor
public class Role extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "role_seq_gen", sequenceName = "role_seq", allocationSize = 1)
    @GeneratedValue(generator = "role_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "code", unique = true, nullable = false, length = 60)
    private String code;

    @Column(name = "name", unique = true, nullable = false, length = 100)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    /**
     * System roles are seeded and cannot be deleted (the bootstrap admin role would otherwise be
     * removable, locking everyone out). They can still have their grants edited.
     */
    @Column(name = "is_system", nullable = false)
    @Builder.Default
    private boolean system = false;
}
