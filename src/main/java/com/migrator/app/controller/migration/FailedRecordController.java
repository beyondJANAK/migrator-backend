package com.migrator.app.controller.migration;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.dto.req.migration.CorrectRecordReq;
import com.migrator.app.dto.req.migration.FailedRecordFilterReq;
import com.migrator.app.dto.req.migration.RecordSelectionReq;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.migration.FailedRecordRetryService;
import com.migrator.app.service.migration.FailedRecordService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * The failed-record queue (Project_Requirement.md §16).
 *
 * <p>Three permissions across the endpoints, and the split is about consequence rather than about
 * which verb the HTTP method is. Reading and exporting are VIEW. Correcting, discarding, reopening
 * and importing are UPDATE - they change this platform's own records and nothing else. <b>Retry is
 * CREATE</b>, because it is the only thing here that writes to somebody's database, and a person
 * trusted to tidy the queue is not automatically a person trusted to insert into production.</p>
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.FailedRecord.FAILED_RECORDS_URL)
public class FailedRecordController extends BaseController {

    private final FailedRecordService failedRecordService;
    private final FailedRecordRetryService retryService;

    @PostMapping(GlobalApiConstants.Generic.PAGE)
    @RequiresPermission(module = ModuleCode.FAILED_RECORDS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> list(@PathVariable Long projectId,
                                                @PathVariable Long runId,
                                                @Valid @RequestBody GlobalApiReq<FailedRecordFilterReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        failedRecordService.list(projectId, runId, request.getData()),
                        Message.SUCCESS, "Failed records fetched"));
    }

    /** How much is left and how it splits - read apart from the list, which shows ten rows of it. */
    @GetMapping(ApiConstants.FailedRecord.SUMMARY)
    @RequiresPermission(module = ModuleCode.FAILED_RECORDS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> summary(@PathVariable Long projectId,
                                                   @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        failedRecordService.summary(projectId, runId),
                        Message.SUCCESS, "Failed record summary fetched"));
    }

    /** One record with its payloads and its whole history. */
    @GetMapping(ApiConstants.FailedRecord.RECORD)
    @RequiresPermission(module = ModuleCode.FAILED_RECORDS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> get(@PathVariable Long projectId,
                                               @PathVariable Long runId,
                                               @PathVariable Long recordId) {
        return ResponseEntity.ok(
                successResponse(
                        failedRecordService.get(projectId, runId, recordId),
                        Message.SUCCESS, "Failed record fetched"));
    }

    /** §16 - edits the source payload this platform holds. The source database is never written to. */
    @PostMapping(ApiConstants.FailedRecord.CORRECT)
    @RequiresPermission(module = ModuleCode.FAILED_RECORDS, action = PermissionAction.UPDATE, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> correct(@PathVariable Long projectId,
                                                   @PathVariable Long runId,
                                                   @PathVariable Long recordId,
                                                   @Valid @RequestBody GlobalApiReq<CorrectRecordReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        failedRecordService.correct(projectId, runId, recordId, request.getData()),
                        Message.UPDATE, "Failed record"));
    }

    /**
     * §16 "Retry failed records" - selected, or every open one when none are named.
     *
     * <p>CREATE, and the only endpoint here that is: this writes rows into the destination database.
     * Everything else on this screen rearranges a queue.</p>
     */
    @PostMapping(ApiConstants.FailedRecord.RETRY)
    @RequiresPermission(module = ModuleCode.FAILED_RECORDS, action = PermissionAction.CREATE, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> retry(@PathVariable Long projectId,
                                                 @PathVariable Long runId,
                                                 @Valid @RequestBody GlobalApiReq<RecordSelectionReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        retryService.retry(projectId, runId, request.getData().getRecordIds()),
                        Message.SUCCESS, "Retry complete"));
    }

    /** §16 "Skip" - abandoned deliberately, with a reason, and kept. */
    @PostMapping(ApiConstants.FailedRecord.DISCARD)
    @RequiresPermission(module = ModuleCode.FAILED_RECORDS, action = PermissionAction.UPDATE, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> discard(@PathVariable Long projectId,
                                                   @PathVariable Long runId,
                                                   @Valid @RequestBody GlobalApiReq<RecordSelectionReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        failedRecordService.discard(projectId, runId, request.getData()),
                        Message.UPDATE, "Failed records"));
    }

    @PostMapping(ApiConstants.FailedRecord.REOPEN)
    @RequiresPermission(module = ModuleCode.FAILED_RECORDS, action = PermissionAction.UPDATE, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> reopen(@PathVariable Long projectId,
                                                  @PathVariable Long runId,
                                                  @Valid @RequestBody GlobalApiReq<RecordSelectionReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        failedRecordService.reopen(projectId, runId, request.getData()),
                        Message.UPDATE, "Failed records"));
    }

    /**
     * §16 - the queue as a spreadsheet, one sheet per destination table.
     *
     * <p>Streamed straight back rather than uploaded to object storage and handed over as a link.
     * The file is generated from the queue as it stands and is stale the moment anything is
     * retried, so storing it would mean keeping something nobody should re-download, and sweeping
     * up the ones nobody did. Reports, which are a record of a point in time, are the case that
     * genuinely wants a bucket - that is slice 12.</p>
     *
     * <p>GET with query parameters rather than a POST body so the browser can fetch it as a
     * download in the ordinary way, and so the filters are in the URL somebody can share.</p>
     */
    @GetMapping(ApiConstants.FailedRecord.EXPORT)
    @RequiresPermission(module = ModuleCode.FAILED_RECORDS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<Resource> export(@PathVariable Long projectId,
                                           @PathVariable Long runId,
                                           @RequestParam(required = false) String status,
                                           @RequestParam(required = false) String failureKind,
                                           @RequestParam(required = false) String errorCategory,
                                           @RequestParam(required = false) String destinationTable) {
        FailedRecordFilterReq filter = new FailedRecordFilterReq();
        filter.setStatus(enumOrNull(com.migrator.app.enums.migration.FailedRecordStatus.class, status));
        filter.setFailureKind(enumOrNull(com.migrator.app.enums.migration.FailureKind.class, failureKind));
        filter.setErrorCategory(
                enumOrNull(com.migrator.app.enums.migration.MigrationErrorCategory.class, errorCategory));
        filter.setDestinationTable(destinationTable);

        byte[] workbook = failedRecordService.export(projectId, runId, filter);
        String filename = "failed-records-run-" + runId + ".xlsx";
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + filename + "\"")
                // Without this the browser's fetch layer cannot read the header it needs to name
                // the file, because the request is cross-origin.
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
                .contentLength(workbook.length)
                .body(new ByteArrayResource(workbook));
    }

    /**
     * §16 - corrections uploaded in bulk, from the file the export produced.
     *
     * <p>UPDATE rather than CREATE: it corrects records that already exist and writes nothing to any
     * destination. Retrying them afterwards is the separate, deliberate act that does.</p>
     */
    @PostMapping(value = ApiConstants.FailedRecord.IMPORT,
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermission(module = ModuleCode.FAILED_RECORDS, action = PermissionAction.UPDATE, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> importCorrections(@PathVariable Long projectId,
                                                             @PathVariable Long runId,
                                                             @RequestPart("file") MultipartFile file) {
        return ResponseEntity.ok(
                successResponse(
                        failedRecordService.importCorrections(projectId, runId, file),
                        Message.SUCCESS, "Corrections imported"));
    }

    /**
     * A query parameter as an enum constant, or null.
     *
     * <p>Null rather than a 400 for an unrecognised value, because every one of these means "all"
     * when absent - so an unknown filter degrades to showing everything rather than to an error page
     * on a link somebody bookmarked before the filter was renamed.</p>
     */
    private <E extends Enum<E>> E enumOrNull(Class<E> type, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(type, value.strip().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
