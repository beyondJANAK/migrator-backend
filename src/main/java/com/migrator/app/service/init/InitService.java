package com.migrator.app.service.init;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.res.DropdownRes;
import com.migrator.app.core.exception.AccessDeniedException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.dto.res.init.CurrentUserRes;
import com.migrator.app.dto.res.init.InitRes;
import com.migrator.app.dto.res.init.ModuleRes;
import com.migrator.app.dto.res.init.ProjectInitRes;
import com.migrator.app.dto.res.rbac.PermissionGrant;
import com.migrator.app.entity.account.User;
import com.migrator.app.entity.rbac.AppModule;
import com.migrator.app.entity.rbac.UserRole;
import com.migrator.app.enums.rbac.ModuleScope;
import com.migrator.app.repo.account.UserRepository;
import com.migrator.app.repo.rbac.AppModuleRepository;
import com.migrator.app.repo.rbac.RoleRepository;
import com.migrator.app.repo.rbac.UserRoleRepository;
import com.migrator.app.service.rbac.PermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Builds the payloads the frontend renders its navigation and buttons from.
 *
 * <p>Split deliberately in two so neither call grows with the size of the account:
 * {@link #getInit} returns system screens plus a slim project list, and
 * {@link #getProjectInit} returns one project's screens on demand. A user with fifty projects pays
 * the same login cost as a user with one.</p>
 */
@Service
@RequiredArgsConstructor
public class InitService {

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final RoleRepository roleRepository;
    private final AppModuleRepository appModuleRepository;
    private final PermissionService permissionService;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    /** App-shell bootstrap: identity + SYSTEM-scope screens + accessible projects (id/name only). */
    public InitRes getInit(String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Long userId = authenticatedUser.getId();
        User user = EntityLookupUtil.findByIdOrThrow(userRepository, userId, "User");

        List<PermissionGrant> grants = permissionService.resolveGrants(userId, null);
        List<ModuleRes> modules = buildModules(ModuleScope.SYSTEM, grants);

        List<Long> systemRoleIds = userRoleRepository.findSystemRoles(userId).stream()
                .map(UserRole::getRoleId).distinct().toList();

        return InitRes.builder()
                .user(CurrentUserRes.builder()
                        .id(user.getId())
                        .username(user.getUsername())
                        .email(user.getEmail())
                        .systemRoles(systemRoleIds.isEmpty() ? List.of() : roleRepository.findNamesByIds(systemRoleIds))
                        .build())
                .modules(modules)
                .projects(buildAccessibleProjects(userId))
                .build();
    }

    /** Per-project bootstrap, fetched when the user opens a project and cached client-side. */
    public ProjectInitRes getProjectInit(Long projectId, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Long userId = authenticatedUser.getId();

        List<UserRole> assignments = userRoleRepository.findProjectRoles(userId, projectId);
        if (assignments.isEmpty()) {
            // No role in this project at all - don't leak that the project exists.
            throw new AccessDeniedException("You do not have access to this project.");
        }

        List<PermissionGrant> grants = permissionService.resolveGrants(userId, projectId);
        List<Long> roleIds = assignments.stream().map(UserRole::getRoleId).distinct().toList();

        return ProjectInitRes.builder()
                .projectId(projectId)
                .modules(buildModules(ModuleScope.PROJECT, grants))
                .roles(roleRepository.findNamesByIds(roleIds))
                .build();
    }

    /**
     * Joins module definitions to the user's grants, keeping only modules they actually hold an
     * action on. Modules with no grant are omitted entirely rather than returned with an empty
     * permission list - the frontend then never has to decide whether to render an empty screen.
     */
    private List<ModuleRes> buildModules(ModuleScope scope, List<PermissionGrant> grants) {
        Map<String, Set<String>> actionsByModule = new LinkedHashMap<>();
        for (PermissionGrant grant : grants) {
            actionsByModule.computeIfAbsent(grant.getModuleCode(), k -> new TreeSet<>()).add(grant.getAction().name());
        }
        if (actionsByModule.isEmpty()) {
            return List.of();
        }

        List<ModuleRes> result = new ArrayList<>();
        for (AppModule module : appModuleRepository.findActiveByScope(scope)) {
            Set<String> actions = actionsByModule.get(module.getCode());
            if (actions == null || actions.isEmpty()) {
                continue;
            }
            result.add(ModuleRes.builder()
                    .code(module.getCode())
                    .name(module.getName())
                    .route(module.getRoute())
                    .icon(module.getIcon())
                    .parentCode(module.getParentCode())
                    .displayOrder(module.getDisplayOrder())
                    .permissions(List.copyOf(actions))
                    .build());
        }
        return result;
    }

    /**
     * Projects the user holds any role in. Names are placeholders until the projects table lands in
     * the project-management slice - at that point this joins to it for the real name; the response
     * shape the frontend consumes does not change.
     */
    private List<DropdownRes> buildAccessibleProjects(Long userId) {
        return userRoleRepository.findAccessibleProjectIds(userId).stream()
                .map(id -> DropdownRes.builder().id(id).name("Project " + id).build())
                .toList();
    }
}
