package com.migrator.app.service.access;

import com.migrator.app.core.exception.AccessDeniedException;
import com.migrator.app.repo.profile.ProfileMemberRepository;
import com.migrator.app.repo.project.ProjectRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Which profiles the caller may run and manage.
 *
 * <p>A profile names a source and a destination, and pulling production into development is the
 * ordinary case, so reaching a profile is its own question rather than one derived from the two
 * databases it names.</p>
 */
@Service
@RequiredArgsConstructor
public class ProfileAccess {

    private final ProfileMemberRepository profileMembers;
    private final ProjectRepository projects;
    private final ProjectAccess projectAccess;

    /** Admins and the project's creator reach every profile in it; everyone else needs assigning. */
    public boolean canReach(Long projectId, Long profileId) {
        return canReach(projectAccess.userId(), projectId, profileId);
    }

    /** Explicit identity for callers off a request thread. */
    public boolean canReach(Long userId, Long projectId, Long profileId) {
        if (userId == null || projectId == null || profileId == null) {
            return false;
        }
        return projectAccess.isSystemAdmin(userId)
                || projects.isCreatedBy(projectId, userId)
                || profileMembers.isAssigned(userId, profileId);
    }

    public void assertCanReach(Long projectId, Long profileId) {
        if (!canReach(projectId, profileId)) {
            throw new AccessDeniedException("You are not assigned to this migration profile.");
        }
    }

    /** True when the caller sees every profile in the project rather than only assigned ones. */
    public boolean reachesAllProfiles(Long projectId) {
        Long userId = projectAccess.userId();
        return userId != null
                && (projectAccess.isSystemAdmin(userId) || projects.isCreatedBy(projectId, userId));
    }
}
