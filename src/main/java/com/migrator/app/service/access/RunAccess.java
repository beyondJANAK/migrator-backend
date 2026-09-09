package com.migrator.app.service.access;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.migrator.app.core.exception.AccessDeniedException;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.repo.connection.DbConnectionRepository;
import com.migrator.app.repo.environment.EnvironmentRepository;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.repo.profile.MigrationProfileRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** One resource policy shared by run APIs and realtime subscriptions. */
@Service
@RequiredArgsConstructor
public class RunAccess {
    private final EntityManager entityManager;
    private final ObjectMapper json;
    private final ProjectAccess projects;
    private final DbConnectionRepository connections;
    private final EnvironmentRepository environments;
    private final MigrationRunRepository runs;
    private final MigrationProfileRepository profiles;

    public MigrationRun require(Long projectId, Long runId) {
        MigrationRun run = runs.findById(runId)
                .filter(candidate -> candidate.getProjectId().equals(projectId))
                .orElseThrow(() -> new AccessDeniedException("Run unavailable."));
        assertReadable(projects.userId(), run);
        return run;
    }

    public void assertReadable(Long userId, MigrationRun run) {
        if (!projects.canAccessEnvironment(userId, run.getProjectId(), null)) deny();
        if (run.getMappingSnapshot() != null) {
            try {
                var plan=json.readTree(run.getMappingSnapshot());
                for (String side:List.of("source","destination")) {
                    var environment=plan.path(side).path("environmentId");
                    if (environment.isNumber() && !projects.canAccessEnvironment(userId,run.getProjectId(),environment.asLong())) deny();
                }
            } catch (JsonProcessingException e) { deny(); }
        }
        checkConnection(userId, run, run.getSourceConnectionId());
        checkConnection(userId, run, run.getDestinationConnectionId());
    }

    private void checkConnection(Long userId, MigrationRun run, Long connectionId) {
        if (connectionId == null) return;
        connections.findById(connectionId)
                .filter(connection -> connection.getProjectId().equals(run.getProjectId()))
                .filter(connection -> projects.canAccessEnvironment(
                        userId, run.getProjectId(), connection.getEnvironmentId()))
                .orElseThrow(() -> new AccessDeniedException("You do not have access to this run's environments."));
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
        var environment = environments.findById(destination.getEnvironmentId())
                .orElseThrow(() -> new BadRequestException("Destination environment unavailable."));
        if (!destination.isEnabled() || !environment.isEnabled() || !destination.getAccessMode().allowsWrites()) {
            throw new BadRequestException("Destination must be enabled and writable.");
        }
        return destination;
    }
    private void deny() { throw new AccessDeniedException("You do not have access to this run's environments."); }
}
