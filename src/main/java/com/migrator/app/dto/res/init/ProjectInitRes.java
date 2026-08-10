package com.migrator.app.dto.res.init;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * Per-project bootstrap payload, returned by {@code GET /init/projects/{projectId}} when the user
 * opens a project. Scoped to one project so the payload stays small no matter how many projects a
 * user can reach.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ProjectInitRes {

    private Long projectId;

    /** PROJECT-scope modules the user may see inside this project, with their actions. */
    private List<ModuleRes> modules;

    /** Names of the roles the user holds in this project - display only. */
    private List<String> roles;
}
