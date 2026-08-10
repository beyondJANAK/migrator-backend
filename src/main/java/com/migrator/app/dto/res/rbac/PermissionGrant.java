package com.migrator.app.dto.res.rbac;

import com.migrator.app.enums.rbac.ModuleScope;
import com.migrator.app.enums.rbac.PermissionAction;

/**
 * One resolved grant, flattened across role -> role_permission -> app_module. Internal projection
 * used to build both the init payload and the permission cache; not returned to clients as-is.
 */
public record PermissionGrant(String moduleCode, ModuleScope scope, PermissionAction action) {
}
