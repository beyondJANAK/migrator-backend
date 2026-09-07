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
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.migration.DryRunService;
import com.migrator.app.service.migration.MigrationRunService;
import com.migrator.app.service.migration.RollbackService;
import com.migrator.app.service.migration.PreflightService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Checking a migration before running one (Project_Requirement.md §14, platform review §20, §26).
 *
 * <p>Three endpoints and three different permissions, because they cost three different things.
 * Preflight introspects two catalogues and is what a person runs to find out whether anything is
 * broken, so it is VIEW. A dry run reads real rows out of a production-sized table and is the same
 * decision as launching a migration minus the writing, so it is CREATE on MIGRATIONS. The preview
 * belongs to the mapping editor and is gated on the profile module instead - someone building a
 * mapping must be able to see what their transformations do without also being allowed to run
 * migrations.</p>
 *
 * <p>All three are POST or GET and none of them writes anything, anywhere. That is the guarantee
 * the whole slice rests on.</p>
 */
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
    public ResponseEntity<GlobalApiRes<?>> preflight(@PathVariable Long projectId,
                                                     @PathVariable Long profileId) {
        return ResponseEntity.ok(
                successResponse(
                        preflightService.check(projectId, profileId),
                        Message.SUCCESS, "Preflight complete"));
    }

    /**
     * §14 - reads a sample of every included table, applies the whole mapping, writes nothing.
     *
     * <p>POST rather than GET despite reading only: it carries options, it is expensive, and it is
     * an action someone takes rather than a page they land on. A GET that dials two external
     * databases and reads thousands of rows is a GET a browser or proxy may retry.</p>
     */
    @PostMapping(ApiConstants.Migration.DRY_RUN)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.CREATE)
    public ResponseEntity<GlobalApiRes<?>> dryRun(@PathVariable Long projectId,
                                                  @PathVariable Long profileId,
                                                  @Valid @RequestBody GlobalApiReq<DryRunReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        dryRunService.run(projectId, profileId, request.getData()),
                        Message.SUCCESS, "Dry run complete"));
    }

    // --- runs that really happen (§15) --------------------------------------------------------

    /**
     * §15 - starts a migration.
     *
     * <p>Returns the run's id immediately; the work happens on the migration executor. Anything a
     * caller can be told up front - the profile is not active, a run is already going, the
     * destination is read-only, production is not confirmed - is refused here rather than becoming
     * a failed run they have to go and read.</p>
     */
    @PostMapping(ApiConstants.Migration.START)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.CREATE)
    public ResponseEntity<GlobalApiRes<?>> startRun(@PathVariable Long projectId,
                                                    @PathVariable Long profileId,
                                                    @Valid @RequestBody GlobalApiReq<StartRunReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        runService.startRun(projectId, profileId, request.getData()),
                        Message.SUCCESS, "Migration started"));
    }

    @PostMapping(ApiConstants.Migration.RUNS + GlobalApiConstants.Generic.PAGE)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> listRuns(@PathVariable Long projectId,
                                                    @Valid @RequestBody GlobalApiReq<RunFilterReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        runService.listRuns(projectId, request.getData()),
                        Message.SUCCESS, "Migration runs fetched"));
    }

    @GetMapping(ApiConstants.Migration.RUN)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> getRun(@PathVariable Long projectId,
                                                  @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        runService.getRun(projectId, runId),
                        Message.SUCCESS, "Migration run fetched"));
    }

    /**
     * §15 "Pause". UPDATE rather than CREATE: it changes a run that exists, and someone trusted to
     * stop a runaway migration is not necessarily someone trusted to start one.
     */
    @PostMapping(ApiConstants.Migration.PAUSE)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> pauseRun(@PathVariable Long projectId,
                                                    @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        runService.pauseRun(projectId, runId),
                        Message.UPDATE, "Migration run"));
    }

    /** §15 "Resume" - continues from the checkpoint, so it starts writing again: CREATE. */
    @PostMapping(ApiConstants.Migration.RESUME)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.CREATE)
    public ResponseEntity<GlobalApiRes<?>> resumeRun(@PathVariable Long projectId,
                                                     @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        runService.resumeRun(projectId, runId),
                        Message.UPDATE, "Migration run"));
    }

    /** §15 "Cancel". Stops the run; it does not undo what has already been written. */
    @PostMapping(ApiConstants.Migration.CANCEL)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> cancelRun(@PathVariable Long projectId,
                                                     @PathVariable Long runId) {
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
    public ResponseEntity<GlobalApiRes<?>> releaseIdentityMap(@PathVariable Long projectId,
                                                              @PathVariable Long runId) {
        return ResponseEntity.ok(
                successResponse(
                        runService.releaseIdentityMap(projectId, runId),
                        Message.DELETED, "Identity map"));
    }

    /** §26 - a few real rows through one table mapping, before and after. */
    @PostMapping(ApiConstants.Migration.PREVIEW)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> preview(@PathVariable Long projectId,
                                                   @PathVariable Long profileId,
                                                   @PathVariable Long tableMappingId,
                                                   @Valid @RequestBody GlobalApiReq<MappingPreviewReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        dryRunService.preview(projectId, profileId, tableMappingId, request.getData()),
                        Message.SUCCESS, "Preview ready"));
    }

    // --- slice 16, undoing a run ------------------------------------------------------------------

    /**
     * What a rollback would delete.
     *
     * <p>VIEW, not DELETE: it removes nothing. It is also deliberately safe to call on a run that
     * cannot be rolled back — the reasons it names are the useful half of that answer, and a screen
     * that could not ask would have to offer the button blind.</p>
     */
    @GetMapping(ApiConstants.Migration.ROLLBACK_PREVIEW)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> rollbackPreview(@PathVariable Long projectId,
                                                           @PathVariable Long runId) {
        return ResponseEntity.ok(successResponse(
                rollbackService.preview(projectId, runId), Message.SUCCESS, "Rollback preview"));
    }

    /**
     * Deletes the rows this run inserted.
     *
     * <p>{@code MIGRATIONS:DELETE} — the same grant that releases an identity map, and the highest
     * this module has. It is the right one: this is the only endpoint in the application that
     * removes data from somebody else's database, and it should not be reachable by anybody who can
     * merely start a migration.</p>
     *
     * <p>POST rather than DELETE. The HTTP verb would read well, but this is not deleting the run —
     * the run row survives and records that it was undone, by whom and when. Naming the resource
     * being deleted would be naming the wrong one.</p>
     */
    @PostMapping(ApiConstants.Migration.ROLLBACK)
    @RequiresPermission(module = ModuleCode.MIGRATIONS, action = PermissionAction.DELETE)
    public ResponseEntity<GlobalApiRes<?>> rollback(@PathVariable Long projectId,
                                                    @PathVariable Long runId) {
        return ResponseEntity.ok(successResponse(
                rollbackService.rollback(projectId, runId), Message.SUCCESS, "Rollback finished"));
    }
}
