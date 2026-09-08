package com.migrator.app.service.report;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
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
import com.migrator.app.service.migration.PreflightService;
import com.migrator.app.service.profile.ProfileService;
import com.migrator.app.service.settings.SystemMetadataService;
import com.migrator.app.service.access.ProjectAccess;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The four reports §18 asks for, plus the review's reconciliation.
 *
 * <p><b>Data only.</b> Nothing here renders anything - no PDF library, no layout, no page breaks.
 * Every report is a JSON document, and the screen that displays it is the same thing that prints
 * it. That split is deliberate: a server-side PDF is a second rendering of the same report that has
 * to be kept in step with the first by hand, and the two drift the moment either is edited. One
 * definition, rendered once.</p>
 *
 * <p>Every report is scoped to one finished run. "Reports across runs" is the history screen, which
 * already answers it; a report is the document you attach to a change record for one migration.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    /** Distinct failures listed individually. Beyond this the tail is noise, and the report says so. */
    private static final int FAILURE_DETAIL_LIMIT = 50;

    private final MigrationRunRepository runRepository;
    private final ProjectAccess projectAccess;
    private final com.migrator.app.service.access.RunAccess runAccess;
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

    // --- §18 Migration Summary --------------------------------------------------------------

    public MigrationSummaryRes migrationSummary(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationRun run = requireRun(projectId, runId);
        List<MigrationRunTable> tables = runTableRepository.findByRun(runId);
        long tableTime = totalTableTimeMs(tables);

        Long duration = durationMs(run.getStartedAt(), run.getFinishedAt());
        return MigrationSummaryRes.builder()
                .meta(meta(ReportType.MIGRATION_SUMMARY, run))
                .totalRows(run.getTotalRows())
                .processedRows(run.getProcessedRows())
                .successRows(run.getSuccessRows())
                .failedRows(run.getFailedRows())
                .skippedRows(run.getSkippedRows())
                .openFailures(failedRecordRepository.countRetryable(runId, ""))
                .durationMs(duration)
                .rowsPerSecond(perSecond(run.getSuccessRows(), duration))
                .tables(tables.stream().map(table -> toRes(table, tableTime)).toList())
                .errorMessage(run.getErrorMessage())
                .build();
    }

    // --- §18 Failure Report -----------------------------------------------------------------

    public FailureReportRes failureReport(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationRun run = requireRun(projectId, runId);
        FailureReportRes.FailureTotalsRes totals = reportMapper.failureTotals(runId);

        return FailureReportRes.builder()
                .meta(meta(ReportType.FAILURE, run))
                .totalFailures(totals.getTotal())
                .dependencyFailures(totals.getDependencies())
                .openFailures(totals.getOpen())
                .resolvedFailures(totals.getResolved())
                .discardedFailures(totals.getDiscarded())
                .byCategory(reportMapper.failuresByCategory(runId))
                .byTable(reportMapper.failuresByTable(runId))
                .details(reportMapper.failureDetails(runId, FAILURE_DETAIL_LIMIT))
                .build();
    }

    // --- §18 Performance Report -------------------------------------------------------------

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
        return PerformanceReportRes.builder()
                .meta(meta(ReportType.PERFORMANCE, run))
                .totalDurationMs(duration)
                .tableTimeMs(tableTime)
                .successRows(run.getSuccessRows())
                .rowsPerSecond(perSecond(run.getSuccessRows(), duration))
                .batchSize(profile.getBatchSize())
                .tables(rows)
                .slowestTable(slowest == null ? null
                        : slowest.getSourceTable() + " → " + slowest.getDestinationTable())
                .slowestTableSharePercent(slowest == null ? null : slowest.getShareOfTimePercent())
                .build();
    }

    // --- §18 Retry Report -------------------------------------------------------------------

    public RetryReportRes retryReport(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationRun run = requireRun(projectId, runId);
        FailureReportRes.FailureTotalsRes totals = reportMapper.failureTotals(runId);

        return RetryReportRes.builder()
                .meta(meta(ReportType.RETRY, run))
                .totalFailures(totals.getTotal())
                .corrected(totals.getCorrected())
                .retryAttempts(totals.getRetryAttempts())
                .resolved(totals.getResolved())
                .stillOpen(totals.getOpen())
                .discarded(totals.getDiscarded())
                .neededMultipleAttempts(totals.getMultipleAttempts())
                .byActor(reportMapper.retryActors(runId))
                .discards(reportMapper.discards(runId))
                .build();
    }

    // --- platform review §41 Reconciliation --------------------------------------------------

    /**
     * Counts the two databases and compares them.
     *
     * <p>Refused while the run is still going, and that refusal is the point rather than caution:
     * reconciling a migration that is still writing would compare a moving target and report a
     * mismatch that resolves itself a minute later. A check nobody can trust is worse than no
     * check.</p>
     *
     * <p>Runs on the request thread and opens both databases, so it is slower than the other four -
     * a count over a large table is a real scan. That cost is the whole value: it is the only report
     * whose numbers do not come from this platform's own bookkeeping.</p>
     */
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

        return ReconciliationRes.builder()
                .meta(meta(ReportType.RECONCILIATION, run))
                // Only a clean sweep counts. A run with one unverifiable table has not been
                // reconciled, and saying otherwise is exactly the false assurance §41 is about.
                .reconciled(mismatched == 0 && notVerified == 0 && !tables.isEmpty())
                .tablesChecked(tables.size())
                .tablesMatched(matched)
                .tablesMismatched(mismatched)
                .tablesNotVerified(notVerified)
                .tables(tables)
                .build();
    }

    // --- internals -------------------------------------------------------------------------------

    private ReportMetaRes meta(ReportType type, MigrationRun run) {
        return ReportMetaRes.builder()
                .type(type)
                .title(type.getLabel())
                .runId(run.getId())
                .projectId(run.getProjectId())
                .projectName(projectRepository.findById(run.getProjectId())
                        .map(Project::getName).orElse(null))
                .profileName(run.getProfileName())
                .profileVersion(run.getProfileVersion())
                // The names recorded on the run, not the profile's current ones — a report about
                // last month's migration must not describe where the profile points today.
                .sourceName(run.getSourceConnectionName())
                .destinationName(run.getDestinationConnectionName())
                .destinationProduction(run.isDestinationProduction())
                .runStartedAt(run.getStartedAt())
                .runFinishedAt(run.getFinishedAt())
                .runStatus(run.getStatus().name())
                .startedByName(usernameOf(run.getCreatedBy()))
                .generatedAt(LocalDateTime.now())
                .generatedByName(usernameOf(authenticatedUser.getId()))
                .system(systemMetadataService.brand())
                .build();
    }

    private SummaryTableRes toRes(MigrationRunTable table, long totalTableTimeMs) {
        Long duration = durationMs(table.getStartedAt(), table.getFinishedAt());
        return SummaryTableRes.builder()
                .runOrder(table.getRunOrder())
                .sourceTable(table.getSourceTable())
                .destinationTable(table.getDestinationTable())
                .status(table.getStatus().name())
                .estimatedRows(table.getEstimatedRows())
                .processedRows(table.getProcessedRows())
                .successRows(table.getSuccessRows())
                .failedRows(table.getFailedRows())
                .skippedRows(table.getSkippedRows())
                .startedAt(table.getStartedAt())
                .finishedAt(table.getFinishedAt())
                .durationMs(duration)
                .rowsPerSecond(perSecond(table.getSuccessRows(), duration))
                .shareOfTimePercent(duration == null || totalTableTimeMs == 0
                        ? null : round((duration * 100.0) / totalTableTimeMs))
                .errorMessage(table.getErrorMessage())
                .build();
    }

    /** Time inside the table loops. The gap to wall-clock is preflight and the deferred pass. */
    private long totalTableTimeMs(List<MigrationRunTable> tables) {
        return tables.stream()
                .map(table -> durationMs(table.getStartedAt(), table.getFinishedAt()))
                .filter(java.util.Objects::nonNull)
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

    /**
     * Loads a run, refusing one from another project.
     *
     * <p>Through {@code requireProfile} as well, exactly as the run and failed-record services do:
     * a report carries row counts and error messages out of somebody's production database, and
     * being able to see a project is not the same as being allowed to read that.</p>
     */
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
