package com.migrator.app.dto.req.project;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * Assigns a user to a project, and to the environments they may work in there.
 *
 * <p>No permissions are carried here. What a member may do comes from their roles, which are
 * app-wide and edited on the Roles screen; this call only decides how far those permissions
 * reach.</p>
 *
 * <p>{@link #allEnvironments} is explicit rather than inferred from an empty
 * {@link #environmentIds}, so a form that submits nothing can never be mistaken for "grant every
 * environment" - it fails validation instead.</p>
 */
@Getter
@Setter
public class ProjectMemberReq {

    @NotNull
    private Long userId;

    /** true = every environment, including ones added later. */
    private boolean allEnvironments;

    /** Required unless {@link #allEnvironments}; the complete set, replacing what they had. */
    private List<Long> environmentIds;
}
