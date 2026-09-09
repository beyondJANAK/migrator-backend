package com.migrator.app.dto.req.rbac;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class AssignRoleReq {

    @NotNull
    private Long userId;

    @NotEmpty
    private List<Long> roleIds;
}
