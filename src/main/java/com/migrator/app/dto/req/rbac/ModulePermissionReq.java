package com.migrator.app.dto.req.rbac;

import com.migrator.app.enums.rbac.PermissionAction;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/** The actions a role is granted on one module. */
@Getter
@Setter
public class ModulePermissionReq {

    @NotBlank
    private String moduleCode;

    @NotEmpty
    private List<PermissionAction> actions;
}
