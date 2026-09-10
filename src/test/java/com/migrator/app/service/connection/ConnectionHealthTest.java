package com.migrator.app.service.connection;

import com.migrator.app.core.crypto.CredentialEncryptionUtil;
import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.controller.connection.ConnectionHealthController;
import com.migrator.app.dto.res.connection.ConnectionTestRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.mapper.connection.ConnectionCheckMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConnectionHealthTest {
    private final ConnectionCheckMapper checks = mock(ConnectionCheckMapper.class);
    private final DynamicDataSourceService source = mock(DynamicDataSourceService.class);
    private final CredentialEncryptionUtil crypto = mock(CredentialEncryptionUtil.class);
    private final ConnectionCheckService service = new ConnectionCheckService(checks, source, crypto);

    @Test void failedProbeIsRecordedWithoutDriverSecrets() {
        DbConnection connection = new DbConnection();
        connection.setHost("db.local"); connection.setPort(5432); connection.setDatabaseName("data");
        connection.setUsername("reader"); connection.setPasswordEncrypted("encrypted");
        when(checks.eligible(1L)).thenReturn(Optional.of(connection));
        when(crypto.decrypt("encrypted")).thenReturn("private-password");
        ConnectionTestRes result = new ConnectionTestRes(false, "private-password in driver error", 42);
        when(source.test("db.local", 5432, "data", "reader", "private-password", false)).thenReturn(result);
        assertSame(result, service.checkSaved(1L, "MANUAL", 7L));
        verify(checks).record(eq(1L), same(result), eq("MANUAL"), argThat(message -> !message.contains("private-password")), eq(7L));
    }

    @Test void disabledOrDeletedConnectionsAreNotDialled() {
        when(checks.eligible(1L)).thenReturn(Optional.empty());
        assertThrows(BadRequestException.class, () -> service.checkSaved(1L, "SCHEDULED", null));
        verifyNoInteractions(source, crypto);
        verify(checks, never()).record(any(), any(), any(), any(), any());
    }

    @Test void accessIsCheckedBeforeReadingOrProbing() {
        ConnectionService connections = mock(ConnectionService.class);
        ConnectionCheckService probe = mock(ConnectionCheckService.class);
        var controller = new ConnectionHealthController(connections, probe, checks, mock(AuthenticatedUser.class));
        when(connections.requireReachableConnection(9L, 1L)).thenThrow(new BadRequestException("unavailable"));
        when(connections.requireUsableConnection(9L, 1L)).thenThrow(new BadRequestException("unavailable"));
        assertThrows(BadRequestException.class, () -> controller.recent(9L, 1L));
        assertThrows(BadRequestException.class, () -> controller.summary(9L, 1L));
        assertThrows(BadRequestException.class, () -> controller.check(9L, 1L));
        verifyNoInteractions(checks, probe);
    }

    @Test void scheduledFailureDoesNotStopOtherConnectionsAndCleanupRemainsEnabled() {
        ConnectionCheckService probe = mock(ConnectionCheckService.class);
        var scheduler = new ConnectionHealthScheduler(checks, probe);
        ReflectionTestUtils.setField(scheduler, "enabled", true);
        ReflectionTestUtils.setField(scheduler, "retentionDays", 30);
        when(checks.nextBatch(0L)).thenReturn(List.of(1L, 2L));
        when(probe.checkSaved(1L, "SCHEDULED", null)).thenThrow(new IllegalStateException("failure"));
        scheduler.probe();
        verify(probe).checkSaved(2L, "SCHEDULED", null);
        ReflectionTestUtils.setField(scheduler, "enabled", false);
        scheduler.purge();
        verify(checks).purge(30);
        clearInvocations(checks, probe);
        scheduler.probe();
        verifyNoInteractions(checks, probe);
    }
}
