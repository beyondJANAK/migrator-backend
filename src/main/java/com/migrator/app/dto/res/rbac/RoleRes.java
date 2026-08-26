package com.migrator.app.dto.res.rbac;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/** A role with its grants, for the role-management screen. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RoleRes {
    private Long id;
    private String code;
    private String name;
    private String description;
    private boolean system;
    private boolean isActive;
    private List<ModulePermissionRes> permissions;
    private int permissionCount;
    private int moduleCount;
    private int userCount;
}
