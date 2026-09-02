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
    // Projects are deliberately not here.
    //
    // They were, and they were the one thing in this payload that could grow without bound: an
    // administrator reaches every project, so login materialised the whole installation. They were
    // sent because the frontend gated project-scoped controls locally, which meant a permission had
    // to mean "this action, on this module, in this project" — three things at once.
    //
    // A permission is a module and an action. Which projects a user may open is a different
    // question, answered by the API: list endpoints filter to what the caller may reach, and
    // anything addressed by id checks it explicitly. So the frontend no longer needs the list, and
    // login no longer carries it.
}
