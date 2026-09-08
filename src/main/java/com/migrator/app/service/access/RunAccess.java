package com.migrator.app.service.access;

import com.migrator.app.core.exception.AccessDeniedException;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.repo.connection.DbConnectionRepository;
import com.migrator.app.repo.environment.EnvironmentRepository;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.repo.profile.MigrationProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** One resource policy shared by run APIs and realtime subscriptions. */
@Service
@RequiredArgsConstructor
public class RunAccess {
    private final jakarta.persistence.EntityManager entityManager;
    private final com.fasterxml.jackson.databind.ObjectMapper json;
    private final ProjectAccess projects;
    private final DbConnectionRepository connections;
    private final EnvironmentRepository environments;
    private final MigrationRunRepository runs;
    private final MigrationProfileRepository profiles;

    public MigrationRun require(Long projectId, Long runId) {
        MigrationRun run = runs.findById(runId).orElseThrow(() -> new AccessDeniedException("Run unavailable."));
        if (!run.getProjectId().equals(projectId)) throw new AccessDeniedException("Run unavailable.");
        assertReadable(projects.userId(), run);
        return run;
    }

    public void assertReadable(Long userId, MigrationRun run) {
        if (!projects.canAccessEnvironment(userId, run.getProjectId(), null)) deny();
        if (run.getMappingSnapshot() != null) {
            try {
                var plan=json.readTree(run.getMappingSnapshot());
                for (String side:java.util.List.of("source","destination")) {
                    var environment=plan.path(side).path("environmentId");
                    if (environment.isNumber() && !projects.canAccessEnvironment(userId,run.getProjectId(),environment.asLong())) deny();
                }
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) { deny(); }
        }
        checkConnection(userId, run, run.getSourceConnectionId());
        checkConnection(userId, run, run.getDestinationConnectionId());
    }

    private void checkConnection(Long userId, MigrationRun run, Long connectionId) {
        if (connectionId == null) return;
        DbConnection connection = connections.findById(connectionId).orElse(null);
        if (connection == null || !connection.getProjectId().equals(run.getProjectId())
                || !projects.canAccessEnvironment(userId, run.getProjectId(), connection.getEnvironmentId())) deny();
    }

    /** Must be called within a transaction; all run mutations acquire this same profile lock. */
    public void lock(MigrationRun run) {
        lockProfile(run.getProfileId());
        entityManager.refresh(run, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
    }
    public void lockProfile(Long profileId) {
        profiles.lockById(profileId).orElseThrow(() -> new BadRequestException("Profile unavailable."));
    }

    public DbConnection writableDestination(MigrationRun run) {
        assertReadable(projects.userId(), run);
        DbConnection destination = connections.findById(run.getDestinationConnectionId())
                .orElseThrow(() -> new BadRequestException("Destination unavailable."));
        var environment = environments.findById(destination.getEnvironmentId())
                .orElseThrow(() -> new BadRequestException("Destination environment unavailable."));
        if (!destination.isEnabled() || !environment.isEnabled() || !destination.getAccessMode().allowsWrites()) {
            throw new BadRequestException("Destination must be enabled and writable.");
        }
        return destination;
    }
    private void deny() { throw new AccessDeniedException("You do not have access to this run's environments."); }
}
