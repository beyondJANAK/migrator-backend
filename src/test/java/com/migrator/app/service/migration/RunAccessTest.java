package com.migrator.app.service.migration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.repo.connection.DbConnectionRepository;
import com.migrator.app.repo.environment.EnvironmentRepository;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.repo.profile.MigrationProfileRepository;
import com.migrator.app.service.access.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RunAccessTest {
    @Test void projectMembershipDoesNotGrantAccessToAnotherEnvironmentOrProject() {
        var projects=mock(ProjectAccess.class);
        var connections=mock(DbConnectionRepository.class);
        var runs=mock(MigrationRunRepository.class);
        var access=new RunAccess(mock(EntityManager.class),new ObjectMapper(),projects,connections,mock(EnvironmentRepository.class),runs,mock(MigrationProfileRepository.class));
        var run=MigrationRun.builder().id(3L).projectId(1L).destinationConnectionId(8L).build();
        when(runs.findById(3L)).thenReturn(Optional.of(run)); when(projects.userId()).thenReturn(2L);
        when(projects.canAccessEnvironment(2L,1L,null)).thenReturn(true);
        when(connections.findById(8L)).thenReturn(Optional.of(DbConnection.builder().id(8L).projectId(1L).environmentId(9L).build()));
        assertThrows(RuntimeException.class,()->access.require(1L,3L));
        assertThrows(RuntimeException.class,()->access.require(7L,3L));
        when(projects.canAccessEnvironment(2L,1L,9L)).thenReturn(true);
        assertSame(run,access.require(1L,3L));
        run.setMappingSnapshot("{\"destination\":{\"environmentId\":10}}");
        assertThrows(RuntimeException.class,()->access.require(1L,3L));
    }
}
