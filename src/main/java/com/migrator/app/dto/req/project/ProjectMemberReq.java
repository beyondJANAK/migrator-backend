package com.migrator.app.dto.req.project;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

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
