package com.migrator.app.dto.res.init;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * The whole bootstrap payload, returned by {@code GET /init} - identity, every screen the user may
 * see, and every project and environment they may work in.
 *
 * <p>One call rather than two. It used to be split because permissions were resolved per project,
 * so the payload grew with the number of projects a user was on. Now that permissions come from
 * app-wide roles and a project only contributes its name and environments, that no longer holds -
 * and a single call means the frontend never has a half-loaded picture of what the user may do.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class InitRes {

    private CurrentUserRes user;

    /** Every module the user's roles grant something on, of either scope. */
    private List<ModuleRes> modules;

    /** Projects the user may open, each with the environments their membership reaches. */
    private List<ProjectInitRes> projects;
}
