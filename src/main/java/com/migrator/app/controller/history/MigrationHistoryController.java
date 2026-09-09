package com.migrator.app.controller.history;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.dto.req.history.HistoryFilterReq;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.history.MigrationHistoryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.History.HISTORY_URL)
public class MigrationHistoryController extends BaseController {

    private final MigrationHistoryService historyService;

    /**
     * POST for a read, like every other paged list in the application: the filter set is larger than
     * a query string carries comfortably, and it is the shape the whole app's table component sends.
     */
    @PostMapping(GlobalApiConstants.Generic.PAGE)
    @RequiresPermission(module = ModuleCode.MIGRATION_HISTORY, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> list(@Valid @RequestBody GlobalApiReq<HistoryFilterReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        historyService.list(request.getData()),
                        Message.SUCCESS, "Migration history fetched"));
    }

    /** Totals over everything the filters match — not over the page being shown. */
    @PostMapping(ApiConstants.History.STATS)
    @RequiresPermission(module = ModuleCode.MIGRATION_HISTORY, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> stats(@Valid @RequestBody GlobalApiReq<HistoryFilterReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        historyService.stats(request.getData()),
                        Message.SUCCESS, "Migration statistics fetched"));
    }

    /** The projects that actually appear in the caller's history, for the screen's filter. */
    @GetMapping(ApiConstants.History.PROJECTS)
    @RequiresPermission(module = ModuleCode.MIGRATION_HISTORY, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> projects() {
        return ResponseEntity.ok(
                successResponse(
                        historyService.projectsWithHistory(),
                        Message.SUCCESS, "Projects fetched"));
    }

    @GetMapping(ApiConstants.History.PROFILES)
    @RequiresPermission(module = ModuleCode.MIGRATION_HISTORY, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> profiles(@RequestParam(required = false) Long projectId) {
        return ResponseEntity.ok(
                successResponse(
                        historyService.profilesWithHistory(projectId),
                        Message.SUCCESS, "Profiles fetched"));
    }
}
