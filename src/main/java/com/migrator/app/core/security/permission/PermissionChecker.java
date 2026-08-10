package com.migrator.app.core.security.permission;

import com.migrator.app.enums.rbac.PermissionAction;

/**
 * The enforcement contract {@link PermissionAspect} depends on, implemented by the RBAC service.
 * Exists so the cross-cutting guard in {@code core} doesn't have to import a feature service
 * directly (keeps the dependency pointing inward).
 */
public interface PermissionChecker {

    /**
     * @param projectId null for a SYSTEM-scope module, otherwise the project being acted in.
     * @throws com.migrator.app.core.exception.AccessDeniedException when the grant is missing.
     */
    void assertPermission(Long userId, Long projectId, String moduleCode, PermissionAction action);
}
