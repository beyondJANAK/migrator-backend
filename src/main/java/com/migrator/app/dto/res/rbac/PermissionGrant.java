package com.migrator.app.dto.res.rbac;

import com.migrator.app.enums.rbac.ModuleScope;
import com.migrator.app.enums.rbac.PermissionAction;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One resolved grant, flattened across role -> role_permission -> app_module. Internal projection
 * used to build both the init payload and the permission cache; not returned to clients as-is.
 *
 * <p>A mutable POJO rather than a record because MyBatis populates it by setter.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PermissionGrant {
    private String moduleCode;
    private ModuleScope scope;
    private PermissionAction action;
}
