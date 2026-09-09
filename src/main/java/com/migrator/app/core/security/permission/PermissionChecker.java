package com.migrator.app.core.security.permission;

import com.migrator.app.enums.rbac.PermissionAction;

public interface PermissionChecker {

    boolean hasPermission(Long userId, String moduleCode, PermissionAction action);
}
