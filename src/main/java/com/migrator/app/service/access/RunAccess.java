package com.migrator.app.service.access;

import com.migrator.app.core.exception.AccessDeniedException;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.repo.connection.DbConnectionRepository;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.repo.profile.MigrationProfileRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** One resource policy shared by run APIs and realtime subscriptions. */
@Service
@RequiredArgsConstructor
public class RunAccess {
    private final EntityManager entityManager;
    private final ProjectAccess projects;
    private final ProfileAccess profileAccess;
    private final DbConnectionRepository connections;
    private final MigrationRunRepository runs;
    private final MigrationProfileRepository profiles;

    public MigrationRun require(Long projectId, Long runId) {
        MigrationRun run = runs.findById(runId)
                .filter(candidate -> candidate.getProjectId().equals(projectId))
                .orElseThrow(() -> new AccessDeniedException("Run unavailable."));
        assertReadable(projects.userId(), run);
        return run;
    }

    // Project access plus assignment to the profile. A profile names both connections, so reaching
    // it is what decides whether a run is yours.
    public void assertReadable(Long userId, MigrationRun run) {
        if (!projects.canAccess(userId, run.getProjectId())) deny();
        if (!profileAccess.canReach(userId, run.getProjectId(), run.getProfileId())) deny();
    }

    /** Must be called within a transaction; all run mutations acquire this same profile lock. */
    public void lock(MigrationRun run) {
        lockProfile(run.getProfileId());
        entityManager.refresh(run, LockModeType.PESSIMISTIC_WRITE);
    }
    public void lockProfile(Long profileId) {
        profiles.lockById(profileId).orElseThrow(() -> new BadRequestException("Profile unavailable."));
    }

    public DbConnection writableDestination(MigrationRun run) {
        assertReadable(projects.userId(), run);
        DbConnection destination = connections.findById(run.getDestinationConnectionId())
                .orElseThrow(() -> new BadRequestException("Destination unavailable."));
        if (!destination.isEnabled() || !destination.getAccessMode().allowsWrites()) {
            throw new BadRequestException("Destination must be enabled and writable.");
        }
        return destination;
    }
    private void deny() { throw new AccessDeniedException("You are not assigned to this migration profile."); }
}
