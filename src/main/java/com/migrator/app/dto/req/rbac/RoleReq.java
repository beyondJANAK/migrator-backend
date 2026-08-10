package com.migrator.app.dto.req.rbac;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/** Save-or-update a role together with its full grant set (id null = create). */
@Getter
@Setter
public class RoleReq {

    private Long id;

    @NotBlank
    @Size(max = 60)
    @Pattern(regexp = "^[A-Z][A-Z0-9_]*$", message = "must be uppercase letters, digits and underscores, starting with a letter")
    private String code;

    @NotBlank
    @Size(max = 100)
    private String name;

    @Size(max = 500)
    private String description;

    @Valid
    private List<ModulePermissionReq> permissions;
}
