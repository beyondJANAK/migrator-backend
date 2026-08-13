package com.migrator.app.dto.req.rbac;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * Replaces a user's app-wide role assignments. {@link #roleIds} is the complete desired set.
 *
 * <p>There is no project scope here by design: what a user may do inside a particular project is
 * granted on that project, as permissions rather than roles
 * ({@link com.migrator.app.dto.req.project.ProjectMemberReq}).</p>
 */
@Getter
@Setter
public class AssignRoleReq {

    @NotNull
    private Long userId;

    @NotEmpty
    private List<Long> roleIds;
}
