package com.migrator.app.service.access;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.exception.AccessDeniedException;
import com.migrator.app.repo.project.ProjectMemberRepository;
import com.migrator.app.repo.project.ProjectRepository;
import com.migrator.app.repo.rbac.UserRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Which projects and environments the signed-in user may work in.
 *
 * <p>The second half of authorization, kept deliberately apart from the first. Method security
 * answers <b>what</b> a user may do - {@code SQL_CONSOLE:VIEW}, {@code CONNECTIONS:CREATE} - and
 * that answer is the same everywhere, because roles are app-wide. This answers <b>where</b> it
 * applies, and it is a different kind of fact: membership, or having created the project, or
 * administering the lot.</p>
 *
 * <p>They were one check once, resolved together inside the permission evaluator. That was wrong in
 * a way that showed: a permission could not be evaluated without also naming a project, every
 * endpoint had to restate its project in a SpEL string, and the frontend needed every project the
 * user could reach shipped at login to re-derive the same answer.</p>
 *
 * <h3>Called from the API, not from a filter</h3>
 * <p>Each project-scoped service method asserts access itself, at the top, before it does anything.
 * That is more typing than an interceptor and it is the right trade: the check sits next to the
 * work, in the same method a reader is already looking at, and it can say something specific about
 * what was refused. A filter would put it somewhere nobody reading the service would think to look.
 * </p>
 *
 * <p>Everything here reads the current user from {@link AuthenticatedUser}, so a call site never
 * passes an id - and therefore can never pass the wrong one.</p>
 */
@Service
@RequiredArgsConstructor
public class ProjectAccess {

    /**
     * The seeded system role that reaches every project.
     *
     * <p>The one role the application itself reasons about. Everything else a role means is data an
     * administrator edits; this is a fact the code has to be able to ask, because it decides who
     * reaches a project without being enrolled in it.</p>
     */
    private static final String ADMIN_ROLE_CODE = "ADMINISTRATOR";

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final UserRoleRepository userRoleRepository;
    private final AuthenticatedUser authenticatedUser;

    // --- the questions --------------------------------------------------------------------------

    /**
     * Whether the user holds the system administrator role.
     *
     * <p>The role, not a module permission. This was {@code PROJECTS:VIEW} at one point, which was
     * plainly wrong: that grant only means "may see the Projects screen", which nearly every user
     * has — so it made everybody an administrator of every project. Reaching all projects is a
     * property of being the system administrator, and nothing else.</p>
     */
    public boolean isSystemAdmin() {
        Long userId = authenticatedUser.getId();
        return userId != null && userRoleRepository.hasRoleCode(userId, ADMIN_ROLE_CODE);
    }

    /** The same question for a caller that already has the id - the list queries need it. */
    public boolean isSystemAdmin(Long userId) {
        return userId != null && userRoleRepository.hasRoleCode(userId, ADMIN_ROLE_CODE);
    }

    /**
     * Whether the user may open this project at all.
     *
     * <p>Three ways in, in the order they are cheapest to answer: the system administrator, the
     * project's creator, or somebody assigned to it. The creator clause is not a nicety - somebody
     * is on a project's screens the instant they create it, before anybody including themselves has
     * been added as a member, so without it creating a project locks you out of it.</p>
     */
    public boolean canAccess(Long projectId) {
        if (projectId == null) {
            return false;
        }
        Long userId = authenticatedUser.getId();
        if (userId == null) {
            return false;
        }
        return isSystemAdmin()
                || projectRepository.isCreatedBy(projectId, userId)
                || projectMemberRepository.isMember(userId, projectId);
    }

    /**
     * Whether the user's assignment reaches one environment inside a project.
     *
     * <p>Narrower than {@link #canAccess}: a member can be confined to staging while the project's
     * live connections stay out of reach. An administrator, and a member whose assignment names no
     * environment, reach all of them.</p>
     */
    public boolean canAccessEnvironment(Long projectId, Long environmentId) {
        return canAccessEnvironment(authenticatedUser.getId(), projectId, environmentId);
    }

    /** Explicit identity for background transports; never depends on a servlet request. */
    public boolean canAccessEnvironment(Long userId, Long projectId, Long environmentId) {
        if (userId == null || projectId == null) return false;
        return isSystemAdmin(userId) || projectRepository.isCreatedBy(projectId, userId)
                || (environmentId == null ? projectMemberRepository.isMember(userId, projectId)
                : projectMemberRepository.coversEnvironment(userId, projectId, environmentId));
    }

    // --- the assertions -------------------------------------------------------------------------

    /**
     * Refuses unless the user may open this project.
     *
     * <p>The line every project-scoped service method starts with. It is what stops the id in the
     * URL being editable into somebody else's data - a list endpoint filters, but a method that
     * takes an id has to be told.</p>
     */
    public void assertCanAccess(Long projectId) {
        if (!canAccess(projectId)) {
            throw new AccessDeniedException("You do not have access to this project.");
        }
    }

    public void assertCanAccessEnvironment(Long projectId, Long environmentId) {
        if (!canAccessEnvironment(projectId, environmentId)) {
            throw new AccessDeniedException(
                    "You do not have access to that environment in this project.");
        }
    }

    /**
     * The current user's id, for the list queries that filter rather than refuse.
     *
     * <p>Exposed so a caller building a scoped query gets the same id these checks use, instead of
     * reaching for the authenticated user separately and drifting.</p>
     */
    public Long userId() {
        return authenticatedUser.getId();
    }
}
