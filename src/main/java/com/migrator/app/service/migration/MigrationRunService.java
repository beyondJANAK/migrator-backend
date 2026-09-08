package com.migrator.app.service.migration;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.res.PaginatedRes;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.handler.PaginatedResHandler;
import com.migrator.app.dto.req.migration.RunFilterReq;
import com.migrator.app.dto.req.migration.StartRunReq;
import com.migrator.app.dto.res.migration.MigrationRunRes;
import com.migrator.app.dto.res.migration.RunFailureSummaryRes;
import com.migrator.app.dto.res.migration.RunTableRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.environment.Environment;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.entity.migration.MigrationRunTable;
import com.migrator.app.entity.profile.MigrationProfile;
import com.migrator.app.enums.migration.MigrationErrorCategory;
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
import com.migrator.app.service.profile.ProfileService;
import com.migrator.app.service.access.ProjectAccess;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Starting, watching and stopping migration runs (Project_Requirement.md §15).
 *
 * <p>Everything here is quick and transactional; the work itself is
 * {@link MigrationOrchestrator}, on its own executor. The split matters for pause and cancel in
 * particular: those write a status and return immediately, and the engine picks the request up at
 * its next batch boundary. Interrupting the thread instead would abandon a batch mid-write and leave
 * rows the checkpoint does not know about.</p>
 */
@Service
@RequiredArgsConstructor
public class MigrationRunService {

    /** Enough failure kinds to act on. The individual records are slice 9's screen. */
    private static final int FAILURE_SUMMARY_LIMIT = 20;

    private final MigrationRunRepository runRepository;
    private final ProjectAccess projectAccess;
    private final com.migrator.app.service.access.RunAccess runAccess;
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

    /**
     * Starts a run.
     *
     * <p>Refused, rather than started and failed, when the profile is not activated, when one of its
     * runs is already in flight, when the destination connection is read-only, or when the
     * destination is production and the caller has not said so. Each of those would otherwise be
     * discovered after the engine had already begun writing.</p>
     */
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

        // §17 - where this run reads from, recorded now rather than joined out to later. The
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
        if (java.util.Objects.equals(run.getCreatedBy(), authenticatedUser.getId()))
            throw new BadRequestException("A different authorized user must approve production runs.");
        runAccess.writableDestination(run);
        executionPlans.assertMatches(run, preflightService.resolve(projectId, run.getProfileId()));
        run.setApprovedBy(authenticatedUser.getId()); run.setApprovedAt(LocalDateTime.now());
        run.setStatus(MigrationStatus.PENDING); runRepository.save(run);
        dispatchAfterCommit(runId);
        return run.getStatus();
    }

    /**
     * §15 "Pause". Records the request; the engine stops at its next batch boundary.
     *
     * <p>Returns the status as it is now - {@code PAUSING}, not {@code PAUSED} - because that is
     * what is true. A screen that showed "paused" the instant the button was pressed would be
     * describing something that has not happened yet, and the run may still write another batch.</p>
     */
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

    /**
     * §15 "Resume".
     *
     * <p>The same run row, re-dispatched. Not a new one: its table rows hold the checkpoints and its
     * id keys the identity map, so continuing under a different id would mean neither could be found
     * - the run would re-read tables it had finished and re-insert rows it had already written.</p>
     */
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

    /**
     * §15 "Cancel". Stops the run; it does <b>not</b> undo what has been written.
     *
     * <p>There is no honest rollback here. The rows are committed in another database, in batches,
     * across tables with foreign keys between them - and "undo" would be a second migration with all
     * the same failure modes and none of the checkpointing. Cancelling stops the writing; deciding
     * what to do with what was written is a person's job.</p>
     */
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
                req.getStatus() == null ? "" : req.getStatus().name(),
                req.getProfileId(),
                req.getSearchValue(),
                req.getPagination()));
    }

    /** One run with its per-table progress and a summary of what failed. */
    public MigrationRunRes getRun(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationRun run = requireRun(projectId, runId);
        MigrationRunRes res = toRes(run);
        res.setTables(runTableRepository.findByRun(runId).stream().map(this::toRes).toList());
        res.setFailureSummary(failureSummary(runId));
        return res;
    }

    /**
     * Whether the identity map for a finished run can be released.
     *
     * <p>Kept as an explicit action rather than done automatically on completion, because the map is
     * what slice 9's retry resolves foreign keys through. Dropping it the moment a run succeeds
     * would make every failed record in that run unretryable - which is the opposite of what a
     * successful-with-failures run needs.</p>
     */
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

    /**
     * Runs the application was executing when it stopped.
     *
     * <p>A row saying RUNNING with no thread behind it is a lie that never corrects itself, and the
     * profile it names can never be run again because the "already in progress" guard believes it.
     * They are moved to PAUSED rather than FAILED because that is what they are: the checkpoints are
     * intact and a resume continues from them.</p>
     */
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

    // --- internals -------------------------------------------------------------------------------

    /**
     * Hands the run to the executor once this transaction has committed.
     *
     * <p>Not simply calling the orchestrator: this method is transactional, so the run row is not
     * visible to any other connection until it commits. The executor picks the task up on a
     * different thread with a different connection, and would look up a run that is not there yet -
     * a race that would show up as a run stuck at PENDING forever, and only under load.</p>
     *
     * <p>Falls back to dispatching immediately when there is no transaction to hang off, so the
     * method is still correct if it is ever called outside one.</p>
     */
    private void dispatchAfterCommit(Long runId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            orchestrator.execute(runId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try { orchestrator.execute(runId); }
                catch (org.springframework.core.task.TaskRejectedException rejected) {
                    runRepository.rejectedDispatch(runId);
                }
            }
        });
    }

    /**
     * Loads a run, refusing one from another project.
     *
     * <p>Goes through {@code requireProfile} as well, so a run whose profile points at a connection
     * the caller cannot reach is not readable either - being able to see a project is not being able
     * to read what was migrated into its production database.</p>
     */
    private MigrationRun requireRun(Long projectId, Long runId) {
        runAccess.require(projectId, runId);
        // Every run-scoped call comes through here.
        projectAccess.assertCanAccess(projectId);
        MigrationRun run = EntityLookupUtil.findByIdOrThrow(runRepository, runId, "Migration run");
        if (!run.getProjectId().equals(projectId)) {
            throw new ResourceNotFoundException("Migration run not found.");
        }
        profileService.requireProfile(projectId, run.getProfileId());
        return run;
    }

    private List<RunFailureSummaryRes> failureSummary(Long runId) {
        List<RunFailureSummaryRes> summary = new ArrayList<>();
        for (Object[] row : failedRecordRepository.summariseByRun(runId, FAILURE_SUMMARY_LIMIT)) {
            summary.add(RunFailureSummaryRes.builder()
                    .category(row[0] == null ? null
                            : MigrationErrorCategory.valueOf(String.valueOf(row[0])))
                    .columnName(row[1] == null ? null : String.valueOf(row[1]))
                    .message(row[2] == null ? null : String.valueOf(row[2]))
                    .occurrences(((Number) row[3]).longValue())
                    .build());
        }
        return summary;
    }

    private MigrationRunRes toRes(MigrationRun run) {
        return MigrationRunRes.builder()
                .id(run.getId())
                .projectId(run.getProjectId())
                .profileId(run.getProfileId())
                .profileName(run.getProfileName())
                .profileVersion(run.getProfileVersion())
                .status(run.getStatus())
                .triggerKind(run.getTriggerKind())
                .resumedFromRunId(run.getResumedFromRunId())
                .startedAt(run.getStartedAt())
                .finishedAt(run.getFinishedAt())
                .totalRows(run.getTotalRows())
                .processedRows(run.getProcessedRows())
                .successRows(run.getSuccessRows())
                .failedRows(run.getFailedRows())
                .skippedRows(run.getSkippedRows())
                .currentTable(run.getCurrentTable())
                .destinationProduction(run.isDestinationProduction())
                .approvedBy(run.getApprovedBy())
                .approvedAt(run.getApprovedAt())
                .rolledBackAt(run.getRolledBackAt())
                .rolledBackRows(run.getRolledBackRows())
                .errorMessage(run.getErrorMessage())
                .build();
    }

    private RunTableRes toRes(MigrationRunTable table) {
        return RunTableRes.builder()
                .id(table.getId())
                .tableMappingId(table.getTableMappingId())
                .sourceTable(table.getSourceTable())
                .destinationTable(table.getDestinationTable())
                .runOrder(table.getRunOrder())
                .status(table.getStatus())
                .estimatedRows(table.getEstimatedRows())
                .processedRows(table.getProcessedRows())
                .successRows(table.getSuccessRows())
                .failedRows(table.getFailedRows())
                .skippedRows(table.getSkippedRows())
                .deferredDone(table.isDeferredDone())
                .startedAt(table.getStartedAt())
                .finishedAt(table.getFinishedAt())
                .errorMessage(table.getErrorMessage())
                .build();
    }
}
