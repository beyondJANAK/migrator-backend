package com.migrator.app.service.dashboard;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.dto.res.dashboard.DashboardRes;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.mapper.dashboard.DashboardMapper;
import com.migrator.app.service.access.ProjectAccess;
import com.migrator.app.service.account.PermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * The dashboard (Project_Requirement.md §19).
 *
 * <p>Read-only and cross-project, like history. Everything it returns is an aggregate over what the
 * caller may reach, and the scoping lives in the mapper rather than here - there is no single
 * project for {@link ProjectAccess#assertCanAccess} to be handed, so the choice is a predicate in
 * the SQL or nothing at all.</p>
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    /**
     * The default window for the trend and the project table.
     *
     * <p>Thirty days: long enough that a weekly rhythm is visible as a rhythm rather than as noise,
     * short enough that a chart of it still has readable day columns.</p>
     */
    private static final int DEFAULT_DAYS = 30;

    /**
     * Bounds on the window a caller may ask for.
     *
     * <p>The upper bound is not arithmetic paranoia. {@code days} is the number of rows
     * {@code generate_series} produces and therefore the number of times the access predicate is
     * evaluated, so an unbounded value turns one query string into an expensive scan. A single day
     * is the floor because a "trend" of nothing is not one.</p>
     */
    private static final int MIN_DAYS = 1;
    private static final int MAX_DAYS = 180;

    /** How many projects and runs the two panels show. Both are glances, not lists. */
    private static final int PROJECT_LIMIT = 8;
    private static final int RUN_LIMIT = 8;

    private final DashboardMapper dashboardMapper;
    private final ProjectAccess projectAccess;
    private final PermissionService permissionService;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    /**
     * Everything the dashboard shows, for the signed-in user, as of now.
     *
     * <p>Four queries behind one call. They are always rendered together and must describe the same
     * moment: served separately, the totals and the chart beneath them could disagree on screen for
     * as long as the slowest of them took to arrive.</p>
     */
    public DashboardRes summary(Integer days) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);

        Long userId = authenticatedUser.getId();
        boolean isAdmin = projectAccess.isSystemAdmin(userId);
        int window = window(days);

        // The user count belongs to the Users screen, so it follows that screen's permission rather
        // than being visible to anybody who can reach a dashboard. Resolved here and passed down,
        // so the figure is never computed for a caller who may not see it.
        boolean includeUsers = permissionService.hasPermission(
                userId, ModuleCode.USERS.code(), PermissionAction.VIEW);

        return DashboardRes.builder()
                .counts(dashboardMapper.getCounts(userId, isAdmin, includeUsers))
                .windowDays(window)
                .trend(dashboardMapper.getTrend(userId, isAdmin, window))
                .projects(dashboardMapper.getProjectActivity(userId, isAdmin, window, PROJECT_LIMIT))
                .recentRuns(dashboardMapper.getRecentRuns(userId, isAdmin, RUN_LIMIT))
                .build();
    }

    /**
     * The window to use, clamped rather than refused.
     *
     * <p>A dashboard is a glance. Rejecting {@code ?days=100000} with a validation error would put an
     * error page where the landing screen should be over a parameter the user did not type; clamping
     * shows the dashboard, and {@code windowDays} in the response says which window it is - so the
     * chart is labelled with what the server did, not with what was asked.</p>
     */
    private int window(Integer days) {
        if (days == null) {
            return DEFAULT_DAYS;
        }
        return Math.clamp(days, MIN_DAYS, MAX_DAYS);
    }
}
