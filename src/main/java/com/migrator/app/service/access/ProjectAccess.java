package com.migrator.app.service.access;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.exception.AccessDeniedException;
import com.migrator.app.repo.project.ProjectMemberRepository;
import com.migrator.app.repo.project.ProjectRepository;
import com.migrator.app.repo.rbac.UserRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ProjectAccess {

    private static final String ADMIN_ROLE_CODE = "ADMINISTRATOR";

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final UserRoleRepository userRoleRepository;
    private final AuthenticatedUser authenticatedUser;

    public boolean isSystemAdmin() {
        Long userId = authenticatedUser.getId();
        return userId != null && userRoleRepository.hasRoleCode(userId, ADMIN_ROLE_CODE);
    }

    /** The same question for a caller that already has the id - the list queries need it. */
    public boolean isSystemAdmin(Long userId) {
        return userId != null && userRoleRepository.hasRoleCode(userId, ADMIN_ROLE_CODE);
    }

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

    public Long userId() {
        return authenticatedUser.getId();
    }
}
