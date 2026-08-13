package com.migrator.app.dto.res.project;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One (user, role name) pair, for labelling members with the roles they hold. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class UserRoleRow {

    private Long userId;

    private String roleName;
}
