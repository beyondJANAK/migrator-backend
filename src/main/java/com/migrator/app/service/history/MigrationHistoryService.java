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
import com.migrator.app.service.account.PermissionService;
import com.migrator.app.service.access.ProjectAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Migration history (Project_Requirement.md §17).
 *
 * <p>Read-only, and across projects rather than inside one. That is the whole reason it exists
 * beside slice 8's run list: the run list answers "how is this profile doing", which is a question
 * about one profile, and history answers "what has this platform done, and when, and by whom",
 * which is a question about the platform. Trying to serve the second from the first would mean
 * picking a project before being able to ask it.</p>
 *
 * <h3>Where the access rule lives</h3>
 * <p>A permission is the conjunction {@link PermissionService} defines: the role grants
 * {@code MIGRATION_HISTORY:VIEW} app-wide, and project membership decides where it applies. The
 * controller's annotation settles the grant. The membership half cannot be an annotation here,
 * because the list spans projects and there is no single project to check - so it is a predicate
 * inside every query, resolved from the same {@code isSystemAdmin} bypass the rest of the
 * application uses rather than reinvented.</p>
 */
@Service
@RequiredArgsConstructor
public class MigrationHistoryService {

    private final MigrationHistoryMapper historyMapper;
    private final ProjectAccess projectAccess;
    private final PermissionService permissionService;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    public PaginatedRes<MigrationHistoryRes> list(HistoryFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Scope scope = scope();
        return PaginatedResHandler.getPaginatedData(historyMapper.getHistory(
                scope.userId(),
                scope.isAdmin(),
                req.getProjectId(),
                req.getProfileId(),
                req.getStatus() == null ? "" : req.getStatus().name(),
                req.getTriggerKind() == null ? "" : req.getTriggerKind().name(),
                startedBy(req, scope),
                req.isProductionOnly(),
                req.getFromDate(),
                req.getToDate(),
                req.getSearchValue(),
                req.getPagination()));
    }

    /**
     * Totals over everything the filters match, not over the page.
     *
     * <p>Its own call rather than a field on the page, so the numbers do not move when somebody
     * turns a page or types in the search box - and so the list stays cheap when a screen only wants
     * the list.</p>
     */
    public HistoryStatsRes stats(HistoryFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Scope scope = scope();
        return historyMapper.getStats(
                scope.userId(),
                scope.isAdmin(),
                req.getProjectId(),
                req.getProfileId(),
                req.getStatus() == null ? "" : req.getStatus().name(),
                req.getTriggerKind() == null ? "" : req.getTriggerKind().name(),
                startedBy(req, scope),
                req.isProductionOnly(),
                req.getFromDate(),
                req.getToDate(),
                req.getSearchValue());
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
        return historyMapper.getProfilesWithHistory(
                scope.userId(), scope.isAdmin(), projectId);
    }

    // --- internals -------------------------------------------------------------------------------

    /** Who is asking, and whether they administer the whole set of projects. */
    private record Scope(Long userId, boolean isAdmin) {
    }

    private Scope scope() {
        Long userId = authenticatedUser.getId();
        return new Scope(userId, projectAccess.isSystemAdmin(userId));
    }

    /**
     * Whose runs to show.
     *
     * <p>{@code mineOnly} wins over an explicit {@code startedBy}, and resolves to the caller's own
     * id on the server. §1's "view own migration history" has to mean the person asking; letting the
     * client send the id it wants would make it a way of reading somebody else's by changing one
     * number - which the project-membership predicate would still bound, but not to one person.</p>
     */
    private Long startedBy(HistoryFilterReq req, Scope scope) {
        return req.isMineOnly() ? scope.userId() : req.getStartedBy();
    }
}
