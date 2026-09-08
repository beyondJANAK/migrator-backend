package com.migrator.app.service.migration;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.profile.MigrationProfile;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.enums.profile.KeyStrategy;
import com.migrator.app.dto.res.migration.PreflightRes;
import com.migrator.app.service.migration.source.SourceHandle;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class ExecutionPlanTest {
    @Test void driftIsRejectedAndOriginalSnapshotIsNotOverwritten() {
        var environments=org.mockito.Mockito.mock(com.migrator.app.repo.environment.EnvironmentRepository.class);
        org.mockito.Mockito.when(environments.findById(1L)).thenReturn(Optional.of(com.migrator.app.entity.environment.Environment.builder().id(1L).production(false).build()));
        var plans=new ExecutionPlanService(new ObjectMapper(),environments,null);
        var connection=DbConnection.builder().id(1L).projectId(1L).environmentId(1L).host("original").port(5432).databaseName("data").schemaName("public").build();
        var profile=MigrationProfile.builder().version(1).batchSize(100).keyStrategy(KeyStrategy.DESTINATION_GENERATED).build();
        var resolved=new PreflightService.Resolved(profile,SourceHandle.ofDatabase(connection),connection,List.of(),Map.of(),Map.of(),Map.of(),List.of(),PreflightRes.builder().passed(true).build());
        String snapshot=plans.capture(resolved);
        var run=MigrationRun.builder().executionId(UUID.randomUUID().toString()).mappingSnapshot(snapshot).build();
        assertDoesNotThrow(()->plans.assertMatches(run,resolved));
        connection.setHost("other-database");
        assertThrows(RuntimeException.class,()->plans.assertMatches(run,resolved));
        assertThrows(RuntimeException.class,()->plans.assertDestination(run,connection));
        assertEquals(snapshot,run.getMappingSnapshot());
    }
    @Test void legacyRunsCannotClaimVerifiedRecovery() {
        var environments=org.mockito.Mockito.mock(com.migrator.app.repo.environment.EnvironmentRepository.class);
        org.mockito.Mockito.when(environments.findById(1L)).thenReturn(Optional.of(com.migrator.app.entity.environment.Environment.builder().id(1L).production(false).build()));
        var plans=new ExecutionPlanService(new ObjectMapper(),environments,null);
        assertThrows(RuntimeException.class,()->plans.read(MigrationRun.builder().mappingSnapshot("{\"tables\":[]}").build()));
    }
}
