package com.migrator.app.core.security.permission;

import com.migrator.app.enums.rbac.PermissionAction;

/**
 * The permission lookup {@link AppPermissionEvaluator} depends on, implemented by the RBAC service.
 * Exists so the security infrastructure in {@code core} doesn't import a feature service directly
 * (keeps the dependency pointing inward).
 */
public interface PermissionChecker {

    /**
     * @param projectId null for a SYSTEM-scope module, otherwise the project being acted in.
     */
    boolean hasPermission(Long userId, Long projectId, String moduleCode, PermissionAction action);
}
