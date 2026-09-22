package com.migrator.app.controller.dashboard;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.dashboard.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Dashboard.DASHBOARD_URL)
public class DashboardController extends BaseController {

    private final DashboardService dashboardService;

    @GetMapping(ApiConstants.Dashboard.COUNTS)
    @RequiresPermission(module = ModuleCode.DASHBOARD, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> counts() {
        return ResponseEntity.ok(successResponse(dashboardService.counts(), Message.SUCCESS, "Dashboard counts fetched"));
    }

    @GetMapping(ApiConstants.Dashboard.TREND)
    @RequiresPermission(module = ModuleCode.DASHBOARD, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> trend(@RequestParam(required = false) Integer days) {
        return ResponseEntity.ok(successResponse(dashboardService.trend(days), Message.SUCCESS, "Activity trend fetched"));
    }

    @GetMapping(ApiConstants.Dashboard.PROJECTS)
    @RequiresPermission(module = ModuleCode.DASHBOARD, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> projects(@RequestParam(required = false) Integer days) {
        return ResponseEntity.ok(successResponse(dashboardService.projects(days), Message.SUCCESS, "Project activity fetched"));
    }

    @GetMapping(ApiConstants.Dashboard.RECENT_RUNS)
    @RequiresPermission(module = ModuleCode.DASHBOARD, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> recentRuns() {
        return ResponseEntity.ok(successResponse(dashboardService.recentRuns(), Message.SUCCESS, "Recent runs fetched"));
    }

    @GetMapping(ApiConstants.Dashboard.FAILURES)
    @RequiresPermission(module = ModuleCode.DASHBOARD, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> failures(@RequestParam(required = false) Integer days) {
        return ResponseEntity.ok(successResponse(dashboardService.failureCategories(days), Message.SUCCESS, "Failure categories fetched"));
    }

}
