package com.migrator.app.dto.req.rbac;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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
    @Size(max = 100)
    private String name;

    @Size(max = 500)
    private String description;

    /**
     * The complete desired grant set - replaces whatever the role had. Sending an empty list
     * revokes everything, which is intentional: partial grant updates would make it impossible to
     * remove the last permission on a module.
     */
    @Valid
    private List<ModulePermissionReq> permissions;
}
