package com.migrator.app.dto.res.init;

import com.migrator.app.core.dto.res.DropdownRes;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * Bootstrap payload for the app shell, returned by {@code GET /init}.
 *
 * <p>Deliberately holds only SYSTEM-scope modules plus a slim id/name list of accessible projects.
 * Per-project permissions are <b>not</b> included - a user on many projects would otherwise pay for
 * all of them on every login. The frontend fetches {@code GET /init/projects/{id}} when a project is
 * actually opened, and caches it per project.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class InitRes {

    private CurrentUserRes user;

    /** SYSTEM-scope modules the user may see (Dashboard, Users, Roles, Projects, Audit Logs). */
    private List<ModuleRes> modules;

    /** Projects this user holds any role in - id + name only. */
    private List<DropdownRes> projects;
}
