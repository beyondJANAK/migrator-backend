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

/**
 * The dashboard (Project_Requirement.md §19).
 *
 * <p>One GET, returning the whole screen. Not nested under a project - the dashboard is the landing
 * page and asks its question across everything the caller can reach, so a path that made them pick
 * a project first could not express it.</p>
 *
 * <p>The annotation checks the grant only: {@code DASHBOARD:VIEW} is app-wide, because roles are.
 * Which projects the figures are computed over is a predicate inside the queries, since there is no
 * single project here to name.</p>
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Dashboard.DASHBOARD_URL)
public class DashboardController extends BaseController {

    private final DashboardService dashboardService;

    /**
     * Counts, trend, busiest projects and recent runs, in one response.
     *
     * <p>GET rather than the POST every paged list uses: there are no filters, only an optional
     * window, so it fits in a query string and is a genuinely cacheable, linkable read.</p>
     *
     * <p>{@code days} is optional and clamped rather than validated, so the landing page renders a
     * dashboard for any value instead of an error page. The response echoes the window it used.</p>
     */
    @GetMapping
    @RequiresPermission(module = ModuleCode.DASHBOARD, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> summary(@RequestParam(required = false) Integer days) {
        return ResponseEntity.ok(
                successResponse(
                        dashboardService.summary(days),
                        Message.SUCCESS, "Dashboard fetched"));
    }
}
