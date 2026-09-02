package com.migrator.app.core.security.permission;

import com.migrator.app.enums.rbac.PermissionAction;

/**
 * The permission lookup {@link AppPermissionEvaluator} depends on, implemented by the RBAC service.
 * Exists so the security infrastructure in {@code core} doesn't import a feature service directly
 * (keeps the dependency pointing inward).
 *
 * <p>A permission is a module and an action, and nothing else. It used to take a project id too,
 * which made it answer two questions at once; where a permission applies is
 * {@link ProjectAccessService}'s.</p>
 */
public interface PermissionChecker {

    boolean hasPermission(Long userId, String moduleCode, PermissionAction action);
}
