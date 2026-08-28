package com.migrator.app.controller.report;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.enums.report.ReportType;
import com.migrator.app.service.report.ReportExcelExporter;
import com.migrator.app.service.report.ReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.Locale;

/**
 * Reports (Project_Requirement.md §18).
 *
 * <p><b>These endpoints return data, not documents.</b> There is no PDF endpoint and no PDF library
 * in this application: the report screen renders what these return, and the browser prints that.
 * One layout, which is the one people have actually looked at — a server-side PDF would be a second
 * rendering of the same report, kept in step with the first by hand, and drifting the first time
 * either is edited.</p>
 *
 * <p>All five are VIEW on REPORTS and all five are reads. Reconciliation is the exception worth
 * knowing about: it opens both databases and counts, so it is markedly slower than the others — and
 * that cost is the whole point, since it is the only one whose numbers do not come from this
 * platform's own bookkeeping.</p>
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Report.REPORTS_URL)
public class ReportController extends BaseController {

    private final ReportService reportService;
    private final ReportExcelExporter excelExporter;

    /** §18 "Migration Summary" — what the run did, table by table. */
    @GetMapping(ApiConstants.Report.SUMMARY)
    @RequiresPermission(module = ModuleCode.REPORTS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> summary(@PathVariable Long projectId,
                                                   @PathVariable Long runId) {
        return ResponseEntity.ok(successResponse(
                reportService.migrationSummary(projectId, runId),
                Message.SUCCESS, "Migration summary"));
    }

    /** §18 "Failure Report" — grouped by category, because that is what somebody acts on. */
    @GetMapping(ApiConstants.Report.FAILURES)
    @RequiresPermission(module = ModuleCode.REPORTS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> failures(@PathVariable Long projectId,
                                                    @PathVariable Long runId) {
        return ResponseEntity.ok(successResponse(
                reportService.failureReport(projectId, runId),
                Message.SUCCESS, "Failure report"));
    }

    /** §18 "Performance Report" — where the time went, table by table. */
    @GetMapping(ApiConstants.Report.PERFORMANCE)
    @RequiresPermission(module = ModuleCode.REPORTS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> performance(@PathVariable Long projectId,
                                                       @PathVariable Long runId) {
        return ResponseEntity.ok(successResponse(
                reportService.performanceReport(projectId, runId),
                Message.SUCCESS, "Performance report"));
    }

    /** §18 "Retry Report" — what was corrected and retried afterwards, and by whom. */
    @GetMapping(ApiConstants.Report.RETRIES)
    @RequiresPermission(module = ModuleCode.REPORTS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> retries(@PathVariable Long projectId,
                                                   @PathVariable Long runId) {
        return ResponseEntity.ok(successResponse(
                reportService.retryReport(projectId, runId),
                Message.SUCCESS, "Retry report"));
    }

    /**
     * Platform review §41 — counts both databases and compares them.
     *
     * <p>The only report that checks rather than reports. Slower than the other four by a wide
     * margin on a large migration, because it really does count.</p>
     */
    @GetMapping(ApiConstants.Report.RECONCILIATION)
    @RequiresPermission(module = ModuleCode.REPORTS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> reconciliation(@PathVariable Long projectId,
                                                          @PathVariable Long runId) {
        return ResponseEntity.ok(successResponse(
                reportService.reconciliation(projectId, runId),
                Message.SUCCESS, "Reconciliation"));
    }

    /**
     * §18 Excel export — any of the five reports as a spreadsheet.
     *
     * <p>One endpoint with a {@code type} parameter rather than five, because the only thing that
     * differs is which report is fetched: the file name, the headers and the download plumbing are
     * identical, and five copies of them is five places for one of them to go stale.</p>
     *
     * <p>Streamed straight back rather than stored in MinIO. A report is generated from the run as
     * it stands and can be regenerated at any time, so keeping a copy would mean holding files
     * nobody re-downloads and sweeping up the ones nobody did.</p>
     */
    @GetMapping(ApiConstants.Report.EXPORT)
    @RequiresPermission(module = ModuleCode.REPORTS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<Resource> export(@PathVariable Long projectId,
                                           @PathVariable Long runId,
                                           @RequestParam String type) {
        ReportType reportType = parse(type);
        byte[] workbook = switch (reportType) {
            case MIGRATION_SUMMARY ->
                    excelExporter.migrationSummary(reportService.migrationSummary(projectId, runId));
            case FAILURE -> excelExporter.failureReport(reportService.failureReport(projectId, runId));
            case PERFORMANCE ->
                    excelExporter.performanceReport(reportService.performanceReport(projectId, runId));
            case RETRY -> excelExporter.retryReport(reportService.retryReport(projectId, runId));
            case RECONCILIATION ->
                    excelExporter.reconciliation(reportService.reconciliation(projectId, runId));
        };

        String filename = reportType.name().toLowerCase(Locale.ROOT).replace('_', '-')
                + "-run-" + runId + ".xlsx";
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                // Without this the browser's fetch layer cannot read the header it needs to name
                // the file, because the request is cross-origin.
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
                .contentLength(workbook.length)
                .body(new ByteArrayResource(workbook));
    }

    /**
     * A report type name, or a refusal naming the valid ones.
     *
     * <p>An error rather than a default, unlike the failed-record export's filters: there is no
     * sensible "all reports" answer, and silently returning the summary when somebody asked for
     * reconciliation would be the worst possible fallback on the one report meant to be trusted.</p>
     */
    private ReportType parse(String type) {
        try {
            return ReportType.valueOf(type.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BadRequestException("Unknown report \"" + type + "\". Valid reports are: "
                    + String.join(", ",
                    Arrays.stream(ReportType.values()).map(Enum::name).toList()) + ".");
        }
    }
}
