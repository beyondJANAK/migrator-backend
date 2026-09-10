package com.migrator.app.service.migration;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.res.PaginatedRes;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.common.NullAwareBeanUtils;
import com.migrator.app.core.utils.handler.PaginatedResHandler;
import com.migrator.app.dto.req.migration.RunFilterReq;
import com.migrator.app.dto.req.migration.StartRunReq;
import com.migrator.app.dto.res.migration.MigrationRunRes;
import com.migrator.app.dto.res.migration.RunFailureSummaryRes;
import com.migrator.app.dto.res.migration.RunTableRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.environment.Environment;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.entity.profile.MigrationProfile;
import com.migrator.app.enums.migration.MigrationStatus;
import com.migrator.app.enums.migration.RunTrigger;
import com.migrator.app.enums.profile.ProfileStatus;
import com.migrator.app.mapper.migration.MigrationRunMapper;
import com.migrator.app.repo.connection.DbConnectionRepository;
import com.migrator.app.repo.environment.EnvironmentRepository;
import com.migrator.app.repo.migration.MigrationFailedRecordRepository;
import com.migrator.app.repo.migration.MigrationIdMapRepository;
import com.migrator.app.repo.migration.MigrationRecordEventRepository;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.repo.migration.MigrationRunTableRepository;
import com.migrator.app.repo.project.ProjectRepository;
import com.migrator.app.service.access.ProjectAccess;
import com.migrator.app.service.access.RunAccess;
import com.migrator.app.service.profile.ProfileService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MigrationRunService {

    private final NullAwareBeanUtils nullAwareBeanUtils;

    /** Enough failure kinds to act on. The individual records are slice 9's screen. */
    private static final int FAILURE_SUMMARY_LIMIT = 20;

    private final MigrationRunRepository runRepository;
    private final ProjectAccess projectAccess;
    private final RunAccess runAccess;
    private final MigrationRunTableRepository runTableRepository;
    private final MigrationFailedRecordRepository failedRecordRepository;
    private final MigrationRecordEventRepository recordEventRepository;
    private final MigrationIdMapRepository idMapRepository;
    private final MigrationRunMapper runMapper;
    private final ProfileService profileService;
    private final ExecutionPlanService executionPlans;
    private final PreflightService preflightService;
    private final ProjectRepository projectRepository;
    private final DbConnectionRepository connectionRepository;
    private final EnvironmentRepository environmentRepository;
    private final MigrationOrchestrator orchestrator;
    private final DestinationWriter destinationWriter;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    @Transactional
    public Long startRun(Long projectId, Long profileId, StartRunReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        runAccess.lockProfile(profileId);
        MigrationProfile profile = profileService.requireProfile(projectId, profileId);

        if (profile.getStatus() != ProfileStatus.ACTIVE) {
            throw new BadRequestException("Only an activated profile can be run. "
                    + profile.getName() + " is " + profile.getStatus().name().toLowerCase() + ".");
        }
        // Two runs of one profile would read the same tables and write the same rows at the same
        // time, and their identity maps would not see each other's keys.
        if (runRepository.countActiveByProfile(profileId) > 0) {
            throw new BadRequestException("A run of this profile is already in progress.");
        }

        DbConnection destination = EntityLookupUtil.findByIdOrThrow(
                connectionRepository, profile.getDestinationConnectionId(), "Destination connection");
        if (!destination.getAccessMode().allowsWrites()) {
            throw new BadRequestException(destination.getName()
                    + " is a read-only connection, so nothing can be migrated into it.");
        }

        Environment environment = EntityLookupUtil.findByIdOrNull(
                environmentRepository, destination.getEnvironmentId());
        boolean production = environment != null && environment.isProduction();

        // profile can be repointed and the connection renamed or deleted, and a history that
        // followed those would end up describing somewhere the data never went.
        DbConnection source = EntityLookupUtil.findByIdOrNull(
                connectionRepository, profile.getSourceConnectionId());
        Environment sourceEnvironment = source == null ? null : EntityLookupUtil.findByIdOrNull(
                environmentRepository, source.getEnvironmentId());
        if (production && !req.isConfirmProduction()) {
            throw new BadRequestException("This writes to " + environment.getName()
                    + ", which is marked production. Confirm the destination before starting.");
        }

        var resolved = preflightService.resolve(projectId, profileId);
        String plan = executionPlans.capture(resolved);
        MigrationRun run = runRepository.save(MigrationRun.builder()
                .executionId(UUID.randomUUID().toString())
                .mappingSnapshot(plan)
                .projectId(projectId)
                .profileId(profileId)
                .profileName(profile.getName())
                .profileVersion(profile.getVersion())
                .status(production ? MigrationStatus.AWAITING_APPROVAL : MigrationStatus.PENDING)
                .triggerKind(RunTrigger.MANUAL)
                .destinationProduction(production)
                // Recorded on the run rather than read back from the environment later: whether
                // this run was approved is a fact about the run, and reclassifying the environment
                // afterwards must not rewrite its history in either direction.
                .approvedBy(null)
                .approvedAt(null)
                .sourceConnectionId(profile.getSourceConnectionId())
                .sourceConnectionName(source == null ? null : source.getName())
                .sourceEnvironmentName(
                        sourceEnvironment == null ? null : sourceEnvironment.getName())
                .destinationConnectionId(profile.getDestinationConnectionId())
                .destinationConnectionName(destination.getName())
                .destinationEnvironmentName(environment == null ? null : environment.getName())
                .build());

        if (!production) dispatchAfterCommit(run.getId());
        return run.getId();
    }

    @Transactional
    public MigrationStatus approveRun(Long projectId, Long runId) {
        MigrationRun run = runAccess.require(projectId, runId);
        runAccess.lock(run);
        if (run.getStatus() != MigrationStatus.AWAITING_APPROVAL)
            throw new BadRequestException("This run is not awaiting approval.");
        if (Objects.equals(run.getCreatedBy(), authenticatedUser.getId()))
            throw new BadRequestException("A different authorized user must approve production runs.");
        runAccess.writableDestination(run);
        executionPlans.assertMatches(run, preflightService.resolve(projectId, run.getProfileId()));
        run.setApprovedBy(authenticatedUser.getId()); run.setApprovedAt(LocalDateTime.now());
        run.setStatus(MigrationStatus.PENDING); runRepository.save(run);
        dispatchAfterCommit(runId);
        return run.getStatus();
    }

    @Transactional
    public MigrationStatus withdrawApproval(Long projectId, Long runId) {
        MigrationRun run = runAccess.require(projectId, runId);
        runAccess.lock(run);
        if (run.getStatus() != MigrationStatus.AWAITING_APPROVAL
                || !Objects.equals(run.getCreatedBy(), authenticatedUser.getId()))
            throw new BadRequestException("Only the requester can withdraw a pending approval request.");
        run.setStatus(MigrationStatus.CANCELLED);
        run.setFinishedAt(LocalDateTime.now());
        runRepository.save(run);
        return run.getStatus();
    }

    @Transactional
    public MigrationStatus rejectRun(Long projectId, Long runId, String reason) {
        MigrationRun run = runAccess.require(projectId, runId);
        runAccess.lock(run);
        if (run.getStatus() != MigrationStatus.AWAITING_APPROVAL)
            throw new BadRequestException("This run is not awaiting approval.");
        if (Objects.equals(run.getCreatedBy(), authenticatedUser.getId()))
            throw new BadRequestException("Cancel your request instead of rejecting it.");
        if (reason == null || reason.isBlank() || reason.length() > 1000)
            throw new BadRequestException("Give a rejection reason of 1–1000 characters.");
        run.setRejectedBy(authenticatedUser.getId());
        run.setRejectedAt(LocalDateTime.now());
        run.setRejectionReason(reason.strip());
        run.setFinishedAt(run.getRejectedAt());
        run.setStatus(MigrationStatus.REJECTED);
        runRepository.save(run);
        return run.getStatus();
    }

    @Transactional
    public MigrationStatus pauseRun(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        runAccess.lock(runAccess.require(projectId, runId));
        MigrationRun run = requireRun(projectId, runId);
        if (!run.getStatus().canPause()) {
            throw new BadRequestException("This run is " + run.getStatus().getLabel().toLowerCase()
                    + " and cannot be paused.");
        }
        run.setStatus(run.getStatus() == MigrationStatus.PENDING ? MigrationStatus.PAUSED : MigrationStatus.PAUSING);
        runRepository.save(run);
        return run.getStatus();
    }

    @Transactional
    public MigrationStatus resumeRun(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        runAccess.lock(runAccess.require(projectId, runId));
        MigrationRun run = requireRun(projectId, runId);
        if (!run.getStatus().canResume()) {
            throw new BadRequestException("Only a paused or failed run can be resumed; this one is "
                    + run.getStatus().getLabel().toLowerCase() + ".");
        }
        if (runRepository.countActiveByProfile(run.getProfileId()) > 0) {
            throw new BadRequestException("Another run of this profile is already in progress.");
        }
        destinationWriter.assertExecutionWritable(run, runAccess.writableDestination(run));
        executionPlans.assertMatches(run, preflightService.resolve(projectId, run.getProfileId()));
        if (run.getRolledBackAt() != null) throw new BadRequestException("A rolled-back run cannot resume.");
        run.setStatus(MigrationStatus.PENDING);
        run.setErrorMessage(null);
        runRepository.save(run);
        dispatchAfterCommit(run.getId());
        return run.getStatus();
    }

    @Transactional
    public MigrationStatus cancelRun(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        runAccess.lock(runAccess.require(projectId, runId));
        MigrationRun run = requireRun(projectId, runId);
        if (!run.getStatus().canCancel()) {
            throw new BadRequestException("This run has already finished.");
        }
        // A paused run holds no thread, so nothing will ever notice a CANCELLING flag - it is
        // settled here instead of being left in a state that never resolves.
        if (run.getStatus() == MigrationStatus.PAUSED || run.getStatus() == MigrationStatus.AWAITING_APPROVAL || run.getStatus() == MigrationStatus.PENDING) {
            run.setStatus(MigrationStatus.CANCELLED);
            run.setFinishedAt(LocalDateTime.now());
        } else {
            run.setStatus(MigrationStatus.CANCELLING);
        }
        runRepository.save(run);
        return run.getStatus();
    }

    public PaginatedRes<MigrationRunRes> listRuns(Long projectId, RunFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");
        return PaginatedResHandler.getPaginatedData(runMapper.getRuns(
                projectId,
                req.getStatus() == null ? "" : req.getStatus(),
                req.getProfileId(),
                req.getSearchValue(),
                req.getPagination()));
    }

    /** One run with its per-table progress and a summary of what failed. */
    public MigrationRunRes getRun(Long projectId, Long runId) {
        requireRun(projectId, runId);
        return runMapper.getRun(projectId, runId)
                .orElseThrow(() -> new BadRequestException("Run unavailable."));
    }

    public List<RunTableRes> getRunTables(Long projectId, Long runId) {
        requireRun(projectId, runId);
        return runMapper.getRunTables(runId);
    }

    public List<RunFailureSummaryRes> getFailureSummary(Long projectId, Long runId) {
        requireRun(projectId, runId);
        return runMapper.getFailureSummary(runId, FAILURE_SUMMARY_LIMIT);
    }

    @Transactional
    public Boolean releaseIdentityMap(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        runAccess.lock(runAccess.require(projectId, runId));
        MigrationRun run = requireRun(projectId, runId);
        if (!run.getStatus().isTerminal()) {
            throw new BadRequestException("The identity map is in use while the run is "
                    + run.getStatus().getLabel().toLowerCase() + ".");
        }
        if (run.getFailedRows() > 0) {
            throw new BadRequestException("This run has " + run.getFailedRows()
                    + " failed record(s). Releasing the identity map would make them unretryable.");
        }
        idMapRepository.deleteAllByRun(runId);
        return true;
    }

    /** Clears a project's runs and everything under them; called when the project itself goes. */
    @Transactional
    public void deleteByProject(Long projectId) {
        projectAccess.assertCanAccess(projectId);
        // Events first: they point at the failed records, so clearing them afterwards would be
        // clearing rows whose owner has already gone.
        recordEventRepository.deleteAllByProject(projectId);
        failedRecordRepository.deleteAllByProject(projectId);
        idMapRepository.deleteAllByProject(projectId);
        runTableRepository.deleteAllByProject(projectId);
        runRepository.deleteAllByProject(projectId);
    }

    @Transactional
    public int recoverInterruptedRuns() {
        List<MigrationRun> interrupted = runRepository.findActive();
        for (MigrationRun run : interrupted) {
            run.setStatus(MigrationStatus.PAUSED);
            run.setCurrentTable(null);
            run.setErrorMessage("The application stopped while this run was in progress. "
                    + "Its checkpoints are intact - resume to continue from where it left off.");
            runRepository.save(run);
        }
        return interrupted.size();
    }

    private void dispatchAfterCommit(Long runId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            orchestrator.execute(runId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try { orchestrator.execute(runId); }
                catch (TaskRejectedException rejected) {
                    runRepository.rejectedDispatch(runId);
                }
            }
        });
    }

    private MigrationRun requireRun(Long projectId, Long runId) {
        // Every run-scoped call comes through here.
        projectAccess.assertCanAccess(projectId);
        MigrationRun run = runAccess.require(projectId, runId);
        if (!run.getProjectId().equals(projectId)) {
            throw new ResourceNotFoundException("Migration run not found.");
        }
        profileService.requireProfile(projectId, run.getProfileId());
        return run;
    }

}
