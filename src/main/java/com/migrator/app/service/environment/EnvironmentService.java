package com.migrator.app.service.environment;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.req.SearchFilter;
import com.migrator.app.core.dto.res.DropdownRes;
import com.migrator.app.core.dto.res.PaginatedRes;
import com.migrator.app.core.utils.handler.PaginatedResHandler;
import com.migrator.app.dto.res.environment.EnvironmentPickRes;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceAlreadyExistsException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.dto.req.environment.EnvironmentOrderReq;
import com.migrator.app.dto.req.environment.EnvironmentReq;
import com.migrator.app.dto.res.environment.EnvironmentRes;
import com.migrator.app.entity.environment.Environment;
import com.migrator.app.mapper.environment.EnvironmentMapper;
import com.migrator.app.repo.environment.EnvironmentRepository;
import com.migrator.app.repo.project.ProjectMemberRepository;
import com.migrator.app.repo.project.ProjectRepository;
import com.migrator.app.service.connection.ConnectionService;
import com.migrator.app.service.account.PermissionService;
import com.migrator.app.service.access.ProjectAccess;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Environment administration inside one project (Project_Requirement.md §3).
 *
 * <p>Every method takes the project id from the URL and validates that the environment really
 * belongs to it. Without that, a caller with access to project A could act on project B's
 * environment simply by pairing A's id in the path with B's id in the body - the {@code
 * @PreAuthorize} guard only ever sees the path.</p>
 */
@Service
@RequiredArgsConstructor
public class EnvironmentService {

    private final EnvironmentRepository environmentRepository;
    private final ProjectAccess projectAccess;
    private final EnvironmentMapper environmentMapper;
    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final ConnectionService connectionService;
    private final PermissionService permissionService;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    /** Create or update (id null = create). Code is create-only, and unique within the project. */
    @Transactional
    public Long saveEnvironment(Long projectId, EnvironmentReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");
        assertNameAvailable(projectId, req.getName(), req.getId());

        Environment environment = req.getId() == null
                ? Environment.builder()
                        .projectId(projectId)
                        .code(req.getCode())
                        .displayOrder(environmentRepository.nextDisplayOrder(projectId))
                        .build()
                : loadInProject(projectId, req.getId());

        environment.setName(req.getName());
        environment.setDescription(req.getDescription());
        if (req.getProduction() != null) {
            environment.setProduction(req.getProduction());
        }

        if (req.getId() == null) {
            assertCodeAvailable(projectId, req.getCode());
        }
        return environmentRepository.save(environment).getId();
    }

    /**
     * The project's environments, filtered to what the caller may see. A member whose access is
     * confined to one environment sees only that one; anyone holding {@code ENVIRONMENTS:VIEW}
     * across the project sees them all.
     */
    public List<EnvironmentRes> listEnvironments(Long projectId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");

        Long userId = authenticatedUser.getId();
        return environmentMapper.getEnvironments(projectId, userId, seesEveryEnvironment(userId, projectId));
    }

    public PaginatedRes<EnvironmentPickRes> pickEnvironments(Long projectId, SearchFilter req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");
        Long userId = authenticatedUser.getId();
        return PaginatedResHandler.getPaginatedData(environmentMapper.pickEnvironments(
                projectId,
                userId,
                seesEveryEnvironment(userId, projectId),
                req.getSearchValue() == null ? "" : req.getSearchValue().trim(),
                req.getPagination()));
    }

    /** Enabled environments as id/name pairs, for pickers (connections, access scopes). */
    public List<DropdownRes> listEnvironmentOptions(Long projectId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");
        return environmentMapper.getEnvironmentOptions(projectId);
    }

    /**
     * The environments one user may work in, for the per-project init payload. Filtered the same
     * way the list is, so the project switcher never names an environment the user cannot open.
     */
    public List<DropdownRes> listAccessibleOptions(Long projectId, Long userId) {
        projectAccess.assertCanAccess(projectId);
        return environmentMapper.getEnvironments(projectId, userId, seesEveryEnvironment(userId, projectId))
                .stream()
                .filter(EnvironmentRes::isEnabled)
                .map(environment -> DropdownRes.builder()
                        .id(environment.getId())
                        .name(environment.getName())
                        .build())
                .toList();
    }

    public EnvironmentRes getEnvironmentById(Long projectId, Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        return toRes(loadInProject(projectId, id));
    }

    /** §3 "Enable / Disable Environment" - a reversible operational toggle, not a delete. */
    @Transactional
    public Boolean toggleEnvironment(Long projectId, Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        Environment environment = loadInProject(projectId, id);
        environment.setEnabled(!environment.isEnabled());
        environmentRepository.save(environment);
        return environment.isEnabled();
    }

    /**
     * Soft-deletes the environment and hard-deletes what only existed inside it - its connections,
     * and the memberships confined to it. Leaving those behind would keep credentials reachable and
     * grant access inside an environment nobody can see, and anything reusing the id would inherit
     * both.
     */
    @Transactional
    public Boolean deleteEnvironment(Long projectId, Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        loadInProject(projectId, id);

        connectionService.deleteByEnvironment(id);
        projectMemberRepository.deleteAllByEnvironment(id);
        environmentRepository.deleteById(id);
        return true;
    }

    /**
     * §3 "Change display order". The complete ordering is applied at once so no two environments
     * can end up claiming the same slot, and every id is checked to belong to this project first -
     * otherwise the call would be a way to reorder another project's environments.
     */
    @Transactional
    public Boolean reorderEnvironments(Long projectId, EnvironmentOrderReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");

        List<Long> ids = req.getEnvironmentIds();
        if (ids.size() != ids.stream().distinct().count()) {
            throw new BadRequestException("The same environment was listed twice.");
        }
        for (Long id : ids) {
            loadInProject(projectId, id);
        }

        for (int position = 0; position < ids.size(); position++) {
            environmentRepository.updateDisplayOrder(projectId, ids.get(position), position + 1);
        }
        return true;
    }

    /**
     * Whether the caller sees the project's environments as a whole: either they administer
     * projects app-wide, or their membership is to the project rather than to named environments.
     * Anyone else sees only the environments they were assigned to.
     */
    private boolean seesEveryEnvironment(Long userId, Long projectId) {
        return projectAccess.isSystemAdmin(userId)
                || projectMemberRepository.coversWholeProject(userId, projectId);
    }

    /** Loads an environment, refusing one that belongs to a different project. */
    private Environment loadInProject(Long projectId, Long id) {
        Environment environment = EntityLookupUtil.findByIdOrThrow(environmentRepository, id, "Environment");
        if (!environment.getProjectId().equals(projectId)) {
            // Same message a missing row gets - whether it exists elsewhere is not this caller's business.
            throw new ResourceNotFoundException("Environment not found.");
        }
        return environment;
    }

    private EnvironmentRes toRes(Environment environment) {
        return EnvironmentRes.builder()
                .id(environment.getId())
                .projectId(environment.getProjectId())
                .code(environment.getCode())
                .name(environment.getName())
                .description(environment.getDescription())
                .displayOrder(environment.getDisplayOrder())
                .enabled(environment.isEnabled())
                .production(environment.isProduction())
                .build();
    }

    /**
     * Deliberately checks soft-deleted rows too: the unique constraint covers them, so reusing a
     * deleted environment's code would fail at the database with an opaque error instead of here.
     */
    private void assertCodeAvailable(Long projectId, String code) {
        environmentRepository.findByProjectAndCode(projectId, code).ifPresent(existing -> {
            throw new ResourceAlreadyExistsException("An environment with this code already exists in the project.");
        });
    }

    private void assertNameAvailable(Long projectId, String name, Long currentId) {
        environmentRepository.findActiveByProjectAndName(projectId, name).ifPresent(existing -> {
            if (!existing.getId().equals(currentId)) {
                throw new ResourceAlreadyExistsException("An environment with this name already exists in the project.");
            }
        });
    }
}
