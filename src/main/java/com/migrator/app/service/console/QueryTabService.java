package com.migrator.app.service.console;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.common.NullAwareBeanUtils;
import com.migrator.app.dto.req.console.QueryTabReq;
import com.migrator.app.dto.req.console.TabOrderReq;
import com.migrator.app.dto.res.console.QueryTabRes;
import com.migrator.app.entity.console.QueryTab;
import com.migrator.app.mapper.console.QueryTabMapper;
import com.migrator.app.repo.console.QueryTabRepository;
import com.migrator.app.repo.project.ProjectRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class QueryTabService {

    /** A tab bar stops being useful long before this; the cap is against runaway autosave, not use. */
    private static final int MAX_TABS_PER_PROJECT = 30;

    private final NullAwareBeanUtils nullAwareBeanUtils;
    private final QueryTabMapper queryTabMapper;
    private final QueryTabRepository queryTabRepository;
    private final ProjectRepository projectRepository;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    /** The caller's tabs in this project, in tab-bar order. */
    public List<QueryTabRes> listTabs(Long projectId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");
        return queryTabMapper.listTabs(authenticatedUser.getId(), projectId);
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
            tab = new QueryTab();
            tab.setUserId(userId);
            tab.setProjectId(projectId);
        } else {
            tab = loadOwn(projectId, req.getId());
        }

        nullAwareBeanUtils.copyProperties(req, tab);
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
        return queryTabRepository.findById(id)
                .filter(tab -> tab.getProjectId().equals(projectId))
                .filter(tab -> tab.getUserId().equals(authenticatedUser.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Tab not found."));
    }

}
