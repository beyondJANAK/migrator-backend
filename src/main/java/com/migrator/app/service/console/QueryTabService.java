package com.migrator.app.service.console;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.dto.req.console.QueryTabReq;
import com.migrator.app.dto.req.console.TabOrderReq;
import com.migrator.app.dto.res.console.QueryTabRes;
import com.migrator.app.entity.console.QueryTab;
import com.migrator.app.repo.console.QueryTabRepository;
import com.migrator.app.repo.project.ProjectRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * The console's saved tabs - the reason a half-written query is still there tomorrow.
 *
 * <p>Tabs are per user and private. That is enforced here rather than by the endpoint guard,
 * because the guard only knows the caller may use the console in this project; it has no way to
 * know that tab 47 is somebody else's. So every read is scoped to the caller's own id, and every
 * write re-checks ownership before touching the row.</p>
 *
 * <p>A tab's {@code connectionId} is remembered but not validated: a tab is text, and it stays
 * valid work even if the connection it was written against is disabled, moved or deleted.
 * Execution is where a connection has to be real and reachable, and that is checked there, on
 * every run - so nothing here can widen what a user can reach.</p>
 */
@Service
@RequiredArgsConstructor
public class QueryTabService {

    /** A tab bar stops being useful long before this; the cap is against runaway autosave, not use. */
    private static final int MAX_TABS_PER_PROJECT = 30;

    private final QueryTabRepository queryTabRepository;
    private final ProjectRepository projectRepository;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    /** The caller's tabs in this project, in tab-bar order. */
    public List<QueryTabRes> listTabs(Long projectId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");
        return queryTabRepository.findByUserAndProject(authenticatedUser.getId(), projectId).stream()
                .map(this::toRes)
                .toList();
    }

    /**
     * Creates or updates a tab. Called on a debounce as the user types, so it has to be cheap and
     * has to be idempotent - the same content saved twice is not an error.
     */
    @Transactional
    public Long saveTab(Long projectId, QueryTabReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Long userId = authenticatedUser.getId();

        QueryTab tab;
        if (req.getId() == null) {
            if (queryTabRepository.countByUserAndProject(userId, projectId) >= MAX_TABS_PER_PROJECT) {
                throw new BadRequestException(
                        "You already have %d tabs open in this project. Close one first."
                                .formatted(MAX_TABS_PER_PROJECT));
            }
            tab = QueryTab.builder()
                    .userId(userId)
                    .projectId(projectId)
                    .build();
        } else {
            tab = loadOwn(projectId, req.getId());
        }

        tab.setTitle(req.getTitle());
        tab.setContent(req.getContent());
        tab.setConnectionId(req.getConnectionId());
        if (req.getDisplayOrder() != null) {
            tab.setDisplayOrder(req.getDisplayOrder());
        }
        return queryTabRepository.save(tab).getId();
    }

    @Transactional
    public Boolean reorderTabs(Long projectId, TabOrderReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        List<Long> ids = req.getTabIds();
        if (ids.size() != ids.stream().distinct().count()) {
            throw new BadRequestException("The same tab was listed twice.");
        }

        List<QueryTab> tabs = ids.stream().map(id -> loadOwn(projectId, id)).toList();
        for (int position = 0; position < tabs.size(); position++) {
            tabs.get(position).setDisplayOrder(position);
        }
        queryTabRepository.saveAll(tabs);
        return true;
    }

    @Transactional
    public Boolean deleteTab(Long projectId, Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        loadOwn(projectId, id);
        queryTabRepository.deleteById(id);
        return true;
    }

    /**
     * Loads one of the caller's own tabs. Someone else's tab, or one in another project, fails the
     * same way a missing one does - that it exists elsewhere is not the caller's business.
     */
    private QueryTab loadOwn(Long projectId, Long id) {
        QueryTab tab = EntityLookupUtil.findByIdOrThrow(queryTabRepository, id, "Tab");
        if (!tab.getProjectId().equals(projectId) || !tab.getUserId().equals(authenticatedUser.getId())) {
            throw new ResourceNotFoundException("Tab not found.");
        }
        return tab;
    }

    private QueryTabRes toRes(QueryTab tab) {
        return QueryTabRes.builder()
                .id(tab.getId())
                .connectionId(tab.getConnectionId())
                .title(tab.getTitle())
                .content(tab.getContent())
                .displayOrder(tab.getDisplayOrder())
                .build();
    }
}
