package com.migrator.app.service.report;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.common.NullAwareBeanUtils;
import com.migrator.app.dto.res.report.FailureReportRes;
import com.migrator.app.dto.res.report.MigrationSummaryRes;
import com.migrator.app.dto.res.report.PerformanceReportRes;
import com.migrator.app.dto.res.report.ReconciliationRes;
import com.migrator.app.dto.res.report.ReportMetaRes;
import com.migrator.app.dto.res.report.RetryReportRes;
import com.migrator.app.dto.res.report.SummaryTableRes;
import com.migrator.app.entity.account.User;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.entity.migration.MigrationRunTable;
import com.migrator.app.entity.profile.MigrationProfile;
import com.migrator.app.entity.project.Project;
import com.migrator.app.enums.report.ReconcileVerdict;
import com.migrator.app.enums.report.ReportType;
import com.migrator.app.mapper.report.ReportMapper;
import com.migrator.app.repo.account.UserRepository;
import com.migrator.app.repo.migration.MigrationFailedRecordRepository;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.repo.migration.MigrationRunTableRepository;
import com.migrator.app.repo.project.ProjectRepository;
import com.migrator.app.service.access.ProjectAccess;
import com.migrator.app.service.access.RunAccess;
import com.migrator.app.service.migration.PreflightService;
import com.migrator.app.service.profile.ProfileService;
import com.migrator.app.service.settings.SystemMetadataService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    private final NullAwareBeanUtils nullAwareBeanUtils;

    /** Distinct failures listed individually. Beyond this the tail is noise, and the report says so. */
    private static final int FAILURE_DETAIL_LIMIT = 50;

    private final MigrationRunRepository runRepository;
    private final ProjectAccess projectAccess;
    private final RunAccess runAccess;
    private final MigrationRunTableRepository runTableRepository;
    private final MigrationFailedRecordRepository failedRecordRepository;
    private final ReportMapper reportMapper;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final ProfileService profileService;
    private final PreflightService preflightService;
    private final ReconciliationService reconciliationService;
    private final SystemMetadataService systemMetadataService;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    public MigrationSummaryRes migrationSummary(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationRun run = requireRun(projectId, runId);
        List<MigrationRunTable> tables = runTableRepository.findByRun(runId);
        long tableTime = totalTableTimeMs(tables);

        Long duration = durationMs(run.getStartedAt(), run.getFinishedAt());
        MigrationSummaryRes mappedMigrationSummaryRes = nullAwareBeanUtils.copy(run, MigrationSummaryRes::new);
        mappedMigrationSummaryRes.setMeta(meta(ReportType.MIGRATION_SUMMARY, run));
        mappedMigrationSummaryRes.setOpenFailures(failedRecordRepository.countRetryable(runId, ""));
        mappedMigrationSummaryRes.setDurationMs(duration);
        mappedMigrationSummaryRes.setRowsPerSecond(perSecond(run.getSuccessRows(), duration));
        mappedMigrationSummaryRes.setTables(tables.stream().map(table -> toRes(table, tableTime)).toList());
        return mappedMigrationSummaryRes;
    }

    public FailureReportRes failureReport(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationRun run = requireRun(projectId, runId);
        FailureReportRes.FailureTotalsRes totals = reportMapper.failureTotals(runId);

        return new FailureReportRes(
                meta(ReportType.FAILURE, run),
                totals.getTotal(),
                totals.getDependencies(),
                totals.getOpen(),
                totals.getResolved(),
                totals.getDiscarded(),
                reportMapper.failuresByCategory(runId),
                reportMapper.failuresByTable(runId),
                reportMapper.failureDetails(runId, FAILURE_DETAIL_LIMIT));
    }

    public PerformanceReportRes performanceReport(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationRun run = requireRun(projectId, runId);
        MigrationProfile profile = profileService.loadProfile(projectId, run.getProfileId());

        List<MigrationRunTable> tables = runTableRepository.findByRun(runId);
        long tableTime = totalTableTimeMs(tables);
        Long duration = durationMs(run.getStartedAt(), run.getFinishedAt());

        // Slowest first: the order somebody tuning a migration should read them in, and the
        // opposite of the run order the summary uses.
        List<SummaryTableRes> rows = new ArrayList<>(
                tables.stream().map(table -> toRes(table, tableTime)).toList());
        rows.sort(Comparator.comparing(
                (SummaryTableRes row) -> row.getDurationMs() == null ? -1L : row.getDurationMs())
                .reversed());

        SummaryTableRes slowest = rows.isEmpty() ? null : rows.get(0);
        return new PerformanceReportRes(
                meta(ReportType.PERFORMANCE, run),
                duration,
                tableTime,
                run.getSuccessRows(),
                perSecond(run.getSuccessRows(), duration),
                profile.getBatchSize(),
                rows,
                slowest == null ? null
                        : slowest.getSourceTable() + " → " + slowest.getDestinationTable(),
                slowest == null ? null : slowest.getShareOfTimePercent());
    }

    public RetryReportRes retryReport(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationRun run = requireRun(projectId, runId);
        FailureReportRes.FailureTotalsRes totals = reportMapper.failureTotals(runId);

        RetryReportRes mappedRetryReportRes = nullAwareBeanUtils.copy(totals, RetryReportRes::new);
        mappedRetryReportRes.setMeta(meta(ReportType.RETRY, run));
        mappedRetryReportRes.setTotalFailures(totals.getTotal());
        mappedRetryReportRes.setStillOpen(totals.getOpen());
        mappedRetryReportRes.setNeededMultipleAttempts(totals.getMultipleAttempts());
        mappedRetryReportRes.setByActor(reportMapper.retryActors(runId));
        mappedRetryReportRes.setDiscards(reportMapper.discards(runId));
        return mappedRetryReportRes;
    }

    public ReconciliationRes reconciliation(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationRun run = requireRun(projectId, runId);
        if (!run.getStatus().isTerminal()) {
            throw new BadRequestException("This run is "
                    + run.getStatus().getLabel().toLowerCase()
                    + ". Reconciling while it is still writing would compare a moving target.");
        }

        PreflightService.Resolved resolved =
                preflightService.resolve(projectId, run.getProfileId());
        List<ReconciliationRes.TableReconcileRes> tables =
                reconciliationService.reconcile(run, resolved);

        int matched = (int) tables.stream()
                .filter(table -> table.getVerdict() == ReconcileVerdict.MATCHED).count();
        int mismatched = (int) tables.stream()
                .filter(table -> table.getVerdict() == ReconcileVerdict.MISMATCH).count();
        int notVerified = (int) tables.stream()
                .filter(table -> table.getVerdict() == ReconcileVerdict.NOT_VERIFIED).count();

        return new ReconciliationRes(
                meta(ReportType.RECONCILIATION, run),
                mismatched == 0 && notVerified == 0 && !tables.isEmpty(),
                tables.size(),
                matched,
                mismatched,
                notVerified,
                tables);
    }

    private ReportMetaRes meta(ReportType type, MigrationRun run) {
        ReportMetaRes mappedReportMetaRes = nullAwareBeanUtils.copy(run, ReportMetaRes::new);
        mappedReportMetaRes.setType(type);
        mappedReportMetaRes.setTitle(type.getLabel());
        mappedReportMetaRes.setRunId(run.getId());
        mappedReportMetaRes.setProjectName(projectRepository.findById(run.getProjectId())
                        .map(Project::getName).orElse(null));
        mappedReportMetaRes.setSourceName(run.getSourceConnectionName());
        mappedReportMetaRes.setDestinationName(run.getDestinationConnectionName());
        mappedReportMetaRes.setRunStartedAt(run.getStartedAt());
        mappedReportMetaRes.setRunFinishedAt(run.getFinishedAt());
        mappedReportMetaRes.setRunStatus(run.getStatus().name());
        mappedReportMetaRes.setStartedByName(usernameOf(run.getCreatedBy()));
        mappedReportMetaRes.setGeneratedAt(LocalDateTime.now());
        mappedReportMetaRes.setGeneratedByName(usernameOf(authenticatedUser.getId()));
        mappedReportMetaRes.setSystem(systemMetadataService.brand());
        return mappedReportMetaRes;
    }

    private SummaryTableRes toRes(MigrationRunTable table, long totalTableTimeMs) {
        Long duration = durationMs(table.getStartedAt(), table.getFinishedAt());
        SummaryTableRes mappedSummaryTableRes = nullAwareBeanUtils.copy(table, SummaryTableRes::new);
        mappedSummaryTableRes.setStatus(table.getStatus().name());
        mappedSummaryTableRes.setDurationMs(duration);
        mappedSummaryTableRes.setRowsPerSecond(perSecond(table.getSuccessRows(), duration));
        mappedSummaryTableRes.setShareOfTimePercent(duration == null || totalTableTimeMs == 0
                        ? null : round((duration * 100.0) / totalTableTimeMs));
        return mappedSummaryTableRes;
    }

    /** Time inside the table loops. The gap to wall-clock is preflight and the deferred pass. */
    private long totalTableTimeMs(List<MigrationRunTable> tables) {
        return tables.stream()
                .map(table -> durationMs(table.getStartedAt(), table.getFinishedAt()))
                .filter(Objects::nonNull)
                .mapToLong(Long::longValue)
                .sum();
    }

    /** Null while unfinished: an elapsed time is not a duration, and averaging one is misleading. */
    private Long durationMs(LocalDateTime from, LocalDateTime to) {
        return from == null || to == null ? null : Duration.between(from, to).toMillis();
    }

    private Double perSecond(long rows, Long durationMs) {
        return durationMs == null || durationMs <= 0 ? null : round(rows * 1000.0 / durationMs);
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private String usernameOf(Long userId) {
        return userId == null ? null
                : userRepository.findInActiveById(userId).map(User::getUsername).orElse(null);
    }

    private MigrationRun requireRun(Long projectId, Long runId) {
        runAccess.require(projectId, runId);
        projectAccess.assertCanAccess(projectId);
        MigrationRun run = EntityLookupUtil.findByIdOrThrow(runRepository, runId, "Migration run");
        if (!run.getProjectId().equals(projectId)) {
            throw new ResourceNotFoundException("Migration run not found.");
        }
        profileService.requireProfile(projectId, run.getProfileId());
        return run;
    }
}
