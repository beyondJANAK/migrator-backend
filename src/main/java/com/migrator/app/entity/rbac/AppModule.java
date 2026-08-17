package com.migrator.app.entity.rbac;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.rbac.ModuleScope;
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
 * One screen in the frontend. Named {@code AppModule} rather than {@code Module} to avoid the
 * clash with {@link java.lang.Module}.
 *
 * <p>{@link #code} is the stable contract between backend guards
 * ({@code @RequiresPermission(module = ModuleCode.CONNECTIONS, ...)}) and the frontend's screen/button
 * gating - it must never change once shipped, unlike {@link #name} which is display text.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "app_modules")
@AllArgsConstructor
@NoArgsConstructor
public class AppModule extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "app_module_seq_gen", sequenceName = "app_module_seq", allocationSize = 1)
    @GeneratedValue(generator = "app_module_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "code", unique = true, nullable = false, length = 60)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    /** Frontend route this module maps to; null for a pure grouping node. */
    @Column(name = "route", length = 200)
    private String route;

    /** Icon name from the frontend's Icon registry. */
    @Column(name = "icon", length = 60)
    private String icon;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope", nullable = false, length = 20)
    private ModuleScope scope;

    /** Self-reference by code (not FK) so seeding order never matters; null for a top-level item. */
    @Column(name = "parent_code", length = 60)
    private String parentCode;

    @Column(name = "display_order", nullable = false)
    @Builder.Default
    private int displayOrder = 0;
}
