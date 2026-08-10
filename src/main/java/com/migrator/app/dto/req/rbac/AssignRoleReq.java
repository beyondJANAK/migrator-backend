package com.migrator.app.dto.req.rbac;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * Replaces a user's role assignments for one scope.
 *
 * <p>{@code projectId == null} targets their system-level roles; a project id targets their roles
 * in that project only, leaving every other project untouched.</p>
 */
@Getter
@Setter
public class AssignRoleReq {

    @NotNull
    private Long userId;

    /** null = system-level assignment. */
    private Long projectId;

    @NotEmpty
    private List<Long> roleIds;
}
