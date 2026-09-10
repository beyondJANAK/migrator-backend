package com.migrator.app.controller.migration;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.dto.req.migration.DryRunReq;
import com.migrator.app.dto.req.migration.MappingPreviewReq;
import com.migrator.app.dto.req.migration.RunFilterReq;
import com.migrator.app.dto.req.migration.StartRunReq;
import com.migrator.app.dto.req.migration.RejectRunReq;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.migration.DryRunService;
import com.migrator.app.service.migration.MigrationRunService;
import com.migrator.app.service.migration.PreflightService;
import com.migrator.app.service.migration.RollbackService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Migration.MIGRATIONS_URL)
public class MigrationController extends BaseController {

    private final PreflightService preflightService;
    private final RollbackService rollbackService;
    private final DryRunService dryRunService;
    private final MigrationRunService runService;

    /** Can this profile run right now - connections, schema, types, ordering, identity. */
    @GetMapping(ApiConstants.Migration.PREFLIGHT)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> preflight(@PathVariable Long projectId, @PathVariable Long profileId) {
        return ResponseEntity.ok(
                successResponse(
                        preflightService.check(projectId, profileId),
                        Message.SUCCESS, "Preflight complete"));
    }

    @PostMapping("/runs/{runId}/approve")
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> approve(@PathVariable Long projectId, @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        runService.approveRun(projectId, runId),
                        Message.SUCCESS, "Run approved"));
    }

    @PostMapping("/runs/{runId}/withdraw")
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.CREATE)
    public ResponseEntity<GlobalApiRes<?>> withdraw(@PathVariable Long projectId, @PathVariable Long runId) {
        return ResponseEntity.ok(successResponse(runService.withdrawApproval(projectId, runId),
                Message.SUCCESS, "Approval request withdrawn"));
    }

    @PostMapping("/runs/{runId}/reject")
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> reject(@PathVariable Long projectId, @PathVariable Long runId, @Valid @RequestBody GlobalApiReq<RejectRunReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        runService.rejectRun(projectId, runId, request.getData().getReason()),
                        Message.SUCCESS, "Run rejected"));
    }

    @PostMapping(ApiConstants.Migration.DRY_RUN)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.CREATE)
    public ResponseEntity<GlobalApiRes<?>> dryRun(@PathVariable Long projectId, @PathVariable Long profileId, @Valid @RequestBody GlobalApiReq<DryRunReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        dryRunService.run(projectId, profileId, request.getData()),
                        Message.SUCCESS, "Dry run complete"));
    }

    @PostMapping(ApiConstants.Migration.START)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.CREATE)
    public ResponseEntity<GlobalApiRes<?>> startRun(@PathVariable Long projectId, @PathVariable Long profileId, @Valid @RequestBody GlobalApiReq<StartRunReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        runService.startRun(projectId, profileId, request.getData()),
                        Message.SUCCESS, "Run requested"));
    }

    @PostMapping(ApiConstants.Migration.RUNS + GlobalApiConstants.Generic.PAGE)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> listRuns(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<RunFilterReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        runService.listRuns(projectId, request.getData()),
                        Message.SUCCESS, "Migration runs fetched"));
    }

    @GetMapping(ApiConstants.Migration.RUN)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> getRun(@PathVariable Long projectId, @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        runService.getRun(projectId, runId),
                        Message.SUCCESS, "Migration run fetched"));
    }

    @GetMapping(ApiConstants.Migration.RUN_TABLES)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> runTables(@PathVariable Long projectId, @PathVariable Long runId) {
        return ResponseEntity.ok(successResponse(runService.getRunTables(projectId, runId), Message.SUCCESS, "Run tables fetched"));
    }

    @GetMapping(ApiConstants.Migration.FAILURE_SUMMARY)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> failureSummary(@PathVariable Long projectId, @PathVariable Long runId) {
        return ResponseEntity.ok(successResponse(runService.getFailureSummary(projectId, runId), Message.SUCCESS, "Failure summary fetched"));
    }

    @PostMapping(ApiConstants.Migration.PAUSE)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> pauseRun(@PathVariable Long projectId, @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        runService.pauseRun(projectId, runId),
                        Message.UPDATE, "Migration run"));
    }

    @PostMapping(ApiConstants.Migration.RESUME)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.CREATE)
    public ResponseEntity<GlobalApiRes<?>> resumeRun(@PathVariable Long projectId, @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        runService.resumeRun(projectId, runId),
                        Message.UPDATE, "Migration run"));
    }

    @PostMapping(ApiConstants.Migration.CANCEL)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> cancelRun(@PathVariable Long projectId, @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        runService.cancelRun(projectId, runId),
                        Message.UPDATE, "Migration run"));
    }

    /**
     * Releases a finished run's identity map. DELETE, because that is what it is: the rows go and
     * the run's failed records stop being retryable, which is why it is refused while any remain.
     */
    @PostMapping(ApiConstants.Migration.RELEASE_ID_MAP)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.DELETE)
    public ResponseEntity<GlobalApiRes<?>> releaseIdentityMap(@PathVariable Long projectId, @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        runService.releaseIdentityMap(projectId, runId),
                        Message.DELETED, "Identity map"));
    }

    @PostMapping(ApiConstants.Migration.PREVIEW)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> preview(@PathVariable Long projectId, @PathVariable Long profileId, @PathVariable Long tableMappingId, @Valid @RequestBody GlobalApiReq<MappingPreviewReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        dryRunService.preview(projectId, profileId, tableMappingId, request.getData()),
                        Message.SUCCESS, "Preview ready"));
    }

    @GetMapping(ApiConstants.Migration.ROLLBACK_PREVIEW)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> rollbackPreview(@PathVariable Long projectId, @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        rollbackService.preview(projectId, runId),
                        Message.SUCCESS, "Rollback preview"));
    }

    @PostMapping(ApiConstants.Migration.ROLLBACK)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.DELETE)
    public ResponseEntity<GlobalApiRes<?>> rollback(@PathVariable Long projectId, @PathVariable Long runId, @RequestBody Map<String, String> body) {
        return ResponseEntity.ok(
                successResponse(
                        rollbackService.rollback(projectId, runId, body.get("confirmation")),
                        Message.SUCCESS, "Rollback finished"));
    }
}
