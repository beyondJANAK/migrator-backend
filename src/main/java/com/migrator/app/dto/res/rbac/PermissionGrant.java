package com.migrator.app.dto.res.rbac;

import com.migrator.app.enums.rbac.ModuleScope;
import com.migrator.app.enums.rbac.PermissionAction;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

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
