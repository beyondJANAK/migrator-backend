package com.migrator.app.dto.res.project;

import com.migrator.app.core.dto.res.DropdownRes;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/** One user assigned to a project, and the roles they hold. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ProjectMemberRes {

    private Long userId;

    private String username;

    private String email;
    /** Role names the member holds; display only, and the same in every project. */
    private List<String> roles;
}
