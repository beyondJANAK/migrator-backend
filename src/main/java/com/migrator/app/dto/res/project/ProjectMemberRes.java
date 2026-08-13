package com.migrator.app.dto.res.project;

import com.migrator.app.core.dto.res.DropdownRes;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/** One user assigned to a project, and the environments their assignment reaches. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ProjectMemberRes {

    private Long userId;

    private String username;

    private String email;

    /** true = every environment in the project, including ones added later. */
    private boolean allEnvironments;

    /** Empty when {@link #allEnvironments} - there is nothing to enumerate. */
    private List<DropdownRes> environments;

    /** Role names the member holds; display only, and the same in every project. */
    private List<String> roles;
}
