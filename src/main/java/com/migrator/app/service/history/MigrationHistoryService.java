package com.migrator.app.service.history;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.res.DropdownRes;
import com.migrator.app.core.dto.res.PaginatedRes;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.handler.PaginatedResHandler;
import com.migrator.app.dto.req.history.HistoryFilterReq;
import com.migrator.app.dto.res.history.HistoryStatsRes;
import com.migrator.app.dto.res.history.MigrationHistoryRes;
import com.migrator.app.mapper.history.MigrationHistoryMapper;
import com.migrator.app.service.access.ProjectAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MigrationHistoryService {

    private final MigrationHistoryMapper historyMapper;
    private final ProjectAccess projectAccess;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    public PaginatedRes<MigrationHistoryRes> list(HistoryFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Scope scope = scope();
        return PaginatedResHandler.getPaginatedData(
                historyMapper.getHistory(
                        scope.userId(), scope.isAdmin(), req.getProjectId(), req.getProfileId(), req.getStatus(), req.getTriggerKind(),
                        startedBy(req, scope), req.isProductionOnly(), req.getFromDate(), req.getToDate(), req.getSearchValue(), req.getPagination()
                )
        );
    }

    public HistoryStatsRes stats(HistoryFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Scope scope = scope();
        return historyMapper.getStats(
                scope.userId(), scope.isAdmin(), req.getProjectId(), req.getProfileId(), req.getStatus(), req.getTriggerKind(),
                startedBy(req, scope), req.isProductionOnly(), req.getFromDate(), req.getToDate(), req.getSearchValue()
        );
    }

    /** The projects that actually appear in this caller's history, for the screen's filter. */
    public List<DropdownRes> projectsWithHistory() {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Scope scope = scope();
        return historyMapper.getProjectsWithHistory(scope.userId(), scope.isAdmin());
    }

    /** The profiles that appear in this caller's history, narrowed by project when one is chosen. */
    public List<DropdownRes> profilesWithHistory(Long projectId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Scope scope = scope();
        return historyMapper.getProfilesWithHistory(scope.userId(), scope.isAdmin(), projectId);
    }

    /** Who is asking, and whether they administer the whole set of projects. */
    private record Scope(Long userId, boolean isAdmin) {
    }

    private Scope scope() {
        Long userId = authenticatedUser.getId();
        return new Scope(userId, projectAccess.isSystemAdmin(userId));
    }

    private Long startedBy(HistoryFilterReq req, Scope scope) {
        return req.isMineOnly() ? scope.userId() : req.getStartedBy();
    }
}
