package com.migrator.app.dto.res.rbac;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/** Actions a role holds on one module. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ModulePermissionRes {
    private Long moduleId;
    private String moduleCode;
    private String moduleName;
    private List<String> actions;
}
