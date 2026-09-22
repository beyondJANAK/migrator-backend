package com.migrator.app.service.dashboard;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.dto.res.dashboard.DashboardCountsRes;
import com.migrator.app.dto.res.dashboard.DashboardFailureRes;
import com.migrator.app.dto.res.dashboard.DashboardProjectRes;
import com.migrator.app.dto.res.dashboard.DashboardRunRes;
import com.migrator.app.dto.res.dashboard.DashboardTrendPointRes;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.mapper.dashboard.DashboardMapper;
import com.migrator.app.service.access.ProjectAccess;
import com.migrator.app.service.account.PermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final int DEFAULT_DAYS = 30;

    private static final int MIN_DAYS = 1;
    private static final int MAX_DAYS = 180;

    /** How many projects and runs the two panels show. Both are glances, not lists. */
    private static final int PROJECT_LIMIT = 8;
    private static final int RUN_LIMIT = 8;

    /** Beyond this the long tail of rare categories crowds out the ones worth acting on. */
    private static final int FAILURE_CATEGORY_LIMIT = 6;

    private final DashboardMapper dashboardMapper;
    private final ProjectAccess projectAccess;
    private final PermissionService permissionService;
    private final AuthenticatedUser authenticatedUser;

    public DashboardCountsRes counts() {
        Long userId = authenticatedUser.getId();
        boolean includeUsers = permissionService.hasPermission(userId, ModuleCode.USERS.code(), PermissionAction.VIEW);
        return dashboardMapper.getCounts(userId, projectAccess.isSystemAdmin(userId), includeUsers);
    }

    public List<DashboardTrendPointRes> trend(Integer days) {
        Long userId = authenticatedUser.getId();
        return dashboardMapper.getTrend(userId, projectAccess.isSystemAdmin(userId), Math.clamp(days == null ? DEFAULT_DAYS : days, MIN_DAYS, MAX_DAYS));
    }

    public List<DashboardProjectRes> projects(Integer days) {
        Long userId = authenticatedUser.getId();
        return dashboardMapper.getProjectActivity(userId, projectAccess.isSystemAdmin(userId), Math.clamp(days == null ? DEFAULT_DAYS : days, MIN_DAYS, MAX_DAYS), PROJECT_LIMIT);
    }

    public List<DashboardRunRes> recentRuns() {
        Long userId = authenticatedUser.getId();
        return dashboardMapper.getRecentRuns(userId, projectAccess.isSystemAdmin(userId), RUN_LIMIT);
    }

    public List<DashboardFailureRes> failureCategories(Integer days) {
        Long userId = authenticatedUser.getId();
        return dashboardMapper.getFailureCategories(userId, projectAccess.isSystemAdmin(userId), Math.clamp(days == null ? DEFAULT_DAYS : days, MIN_DAYS, MAX_DAYS), FAILURE_CATEGORY_LIMIT);
    }
}
