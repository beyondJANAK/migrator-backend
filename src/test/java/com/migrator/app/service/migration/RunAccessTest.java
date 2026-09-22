package com.migrator.app.service.migration;

import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.repo.connection.DbConnectionRepository;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.repo.profile.MigrationProfileRepository;
import com.migrator.app.service.access.ProfileAccess;
import com.migrator.app.service.access.ProjectAccess;
import com.migrator.app.service.access.RunAccess;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RunAccessTest {

    @Test
    void projectMembershipAloneDoesNotGrantARunWithoutTheProfileAssignment() {
        var projects = mock(ProjectAccess.class);
        var profiles = mock(ProfileAccess.class);
        var runs = mock(MigrationRunRepository.class);
        var access = new RunAccess(mock(EntityManager.class), projects, profiles,
                mock(DbConnectionRepository.class), runs, mock(MigrationProfileRepository.class));

        var run = MigrationRun.builder().id(3L).projectId(1L).profileId(5L)
                .destinationConnectionId(8L).build();
        when(runs.findById(3L)).thenReturn(Optional.of(run));
        when(projects.userId()).thenReturn(2L);
        when(projects.canAccess(2L, 1L)).thenReturn(true);

        assertThrows(RuntimeException.class, () -> access.require(1L, 3L));
        // A run reached through the wrong project id is not this project's run.
        assertThrows(RuntimeException.class, () -> access.require(7L, 3L));

        when(profiles.canReach(2L, 1L, 5L)).thenReturn(true);
        assertSame(run, access.require(1L, 3L));
    }

    @Test
    void theProfileAssignmentDoesNotSubstituteForProjectAccess() {
        var projects = mock(ProjectAccess.class);
        var profiles = mock(ProfileAccess.class);
        var runs = mock(MigrationRunRepository.class);
        var access = new RunAccess(mock(EntityManager.class), projects, profiles,
                mock(DbConnectionRepository.class), runs, mock(MigrationProfileRepository.class));

        var run = MigrationRun.builder().id(3L).projectId(1L).profileId(5L).build();
        when(runs.findById(3L)).thenReturn(Optional.of(run));
        when(projects.userId()).thenReturn(2L);
        when(profiles.canReach(2L, 1L, 5L)).thenReturn(true);
        when(projects.canAccess(2L, 1L)).thenReturn(false);

        assertThrows(RuntimeException.class, () -> access.require(1L, 3L));
    }
}
