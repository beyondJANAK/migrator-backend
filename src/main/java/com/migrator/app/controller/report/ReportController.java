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

@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Report.REPORTS_URL)
public class ReportController extends BaseController {

    private final ReportService reportService;
    private final ReportExcelExporter excelExporter;

    @GetMapping(ApiConstants.Report.SUMMARY)
    @RequiresPermission(module = ModuleCode.REPORTS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> summary(@PathVariable Long projectId, @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        reportService.migrationSummary(projectId, runId),
                        Message.SUCCESS, "Migration summary"));
    }

    @GetMapping(ApiConstants.Report.FAILURES)
    @RequiresPermission(module = ModuleCode.REPORTS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> failures(@PathVariable Long projectId, @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        reportService.failureReport(projectId, runId),
                        Message.SUCCESS, "Failure report"));
    }

    @GetMapping(ApiConstants.Report.PERFORMANCE)
    @RequiresPermission(module = ModuleCode.REPORTS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> performance(@PathVariable Long projectId, @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        reportService.performanceReport(projectId, runId),
                        Message.SUCCESS, "Performance report"));
    }

    @GetMapping(ApiConstants.Report.RETRIES)
    @RequiresPermission(module = ModuleCode.REPORTS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> retries(@PathVariable Long projectId, @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        reportService.retryReport(projectId, runId),
                        Message.SUCCESS, "Retry report"));
    }

    @GetMapping(ApiConstants.Report.RECONCILIATION)
    @RequiresPermission(module = ModuleCode.REPORTS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> reconciliation(@PathVariable Long projectId, @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        reportService.reconciliation(projectId, runId),
                        Message.SUCCESS, "Reconciliation"));
    }

    @GetMapping(ApiConstants.Report.EXPORT)
    @RequiresPermission(module = ModuleCode.REPORTS, action = PermissionAction.VIEW)
    public ResponseEntity<Resource> export(@PathVariable Long projectId, @PathVariable Long runId, @RequestParam String type) {
        ReportType reportType = parse(type);
        byte[] workbook = switch (reportType) {
            case MIGRATION_SUMMARY -> excelExporter.migrationSummary(reportService.migrationSummary(projectId, runId));
            case FAILURE -> excelExporter.failureReport(reportService.failureReport(projectId, runId));
            case PERFORMANCE -> excelExporter.performanceReport(reportService.performanceReport(projectId, runId));
            case RETRY -> excelExporter.retryReport(reportService.retryReport(projectId, runId));
            case RECONCILIATION -> excelExporter.reconciliation(reportService.reconciliation(projectId, runId));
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
