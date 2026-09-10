package com.migrator.app.service.migration;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.enums.migration.MigrationStatus;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.service.access.RunAccess;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductionApprovalTest {
    @Mock RunAccess access;
    @Mock AuthenticatedUser user;
    @Mock MigrationRunRepository runs;
    @Mock ExecutionPlanService plans;
    @Mock PreflightService preflight;
    @Mock MigrationOrchestrator engine;
    @InjectMocks MigrationRunService service;
    @Test void requesterCannotApproveOwnRun() {
        var run=MigrationRun.builder().id(1L).status(MigrationStatus.AWAITING_APPROVAL).build();run.setCreatedBy(2L);
        when(access.require(7L,1L)).thenReturn(run);when(user.getId()).thenReturn(2L);
        assertThrows(RuntimeException.class,()->service.approveRun(7L,1L));
        verifyNoInteractions(engine);verify(runs,never()).save(any());
    }
    @Test void differentAuthorizedUserApprovesBeforeDispatch() {
        var run=MigrationRun.builder().id(1L).profileId(3L).status(MigrationStatus.AWAITING_APPROVAL).build();run.setCreatedBy(2L);
        when(access.require(7L,1L)).thenReturn(run);when(user.getId()).thenReturn(4L);
        assertEquals(MigrationStatus.PENDING,service.approveRun(7L,1L));
        assertEquals(4L,run.getApprovedBy());assertNotNull(run.getApprovedAt());
        var order=inOrder(access,plans,runs,engine);
        order.verify(access).writableDestination(run);order.verify(plans).assertMatches(eq(run),any());
        order.verify(runs).save(run);order.verify(engine).execute(1L);
    }

    @Test void rejectionRecordsDecisionWithoutDispatching() {
        var run = pendingRun();
        when(user.getId()).thenReturn(4L);
        assertEquals(MigrationStatus.REJECTED, service.rejectRun(7L, 1L, "  Wrong destination  "));
        assertEquals(4L, run.getRejectedBy());
        assertEquals("Wrong destination", run.getRejectionReason());
        assertNotNull(run.getRejectedAt());
        assertEquals(run.getRejectedAt(), run.getFinishedAt());
        assertNull(run.getApprovedBy());
        assertFalse(run.getStatus().canResume());
        assertTrue(run.getStatus().isTerminal());
        verify(access).lock(run);
        verify(runs).save(run);
        verifyNoInteractions(engine, preflight, plans);
    }

    @Test void requesterMustWithdrawInsteadOfRejecting() {
        pendingRun();
        when(user.getId()).thenReturn(2L);
        assertThrows(RuntimeException.class, () -> service.rejectRun(7L, 1L, "No longer needed"));
        verify(runs, never()).save(any());
        verifyNoInteractions(engine);
    }

    @Test void rejectionRequiresAReason() {
        pendingRun();
        when(user.getId()).thenReturn(4L);
        assertThrows(RuntimeException.class, () -> service.rejectRun(7L, 1L, " "));
        assertThrows(RuntimeException.class, () -> service.rejectRun(7L, 1L, "x".repeat(1001)));
        verify(runs, never()).save(any());
        verifyNoInteractions(engine);
    }

    @Test void decisionsUseTheStateRefreshedUnderTheLock() {
        var run = pendingRun();
        doAnswer(invocation -> { run.setStatus(MigrationStatus.REJECTED); return null; }).when(access).lock(run);
        assertThrows(RuntimeException.class, () -> service.approveRun(7L, 1L));
        assertThrows(RuntimeException.class, () -> service.rejectRun(7L, 1L, "Already decided"));
        verify(runs, never()).save(any());
        verifyNoInteractions(engine);
    }

    @Test void requesterCanWithdrawButAnotherUserCannot() {
        var run = pendingRun();
        when(user.getId()).thenReturn(4L);
        assertThrows(RuntimeException.class, () -> service.withdrawApproval(7L, 1L));
        when(user.getId()).thenReturn(2L);
        assertEquals(MigrationStatus.CANCELLED, service.withdrawApproval(7L, 1L));
        assertNotNull(run.getFinishedAt());
        assertNull(run.getRejectedBy());
        verifyNoInteractions(engine);
    }

    private MigrationRun pendingRun() {
        var run = new MigrationRun();
        run.setId(1L);
        run.setProfileId(3L);
        run.setCreatedBy(2L);
        run.setStatus(MigrationStatus.AWAITING_APPROVAL);
        when(access.require(7L, 1L)).thenReturn(run);
        return run;
    }
}
