package com.migrator.app.service.init;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.res.DropdownRes;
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
import com.migrator.app.repo.account.UserRepository;
import com.migrator.app.repo.rbac.AppModuleRepository;
import com.migrator.app.repo.rbac.RoleRepository;
import com.migrator.app.repo.rbac.UserRoleRepository;
import com.migrator.app.service.environment.EnvironmentService;
import com.migrator.app.service.project.ProjectService;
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
 * Builds the single payload the frontend renders its navigation and buttons from.
 *
 * <p>One call, because permissions no longer vary by project: roles decide what a user may do
 * anywhere, and a project only adds where. A user on fifty projects pays fifty names and their
 * environment lists - not fifty permission resolutions.</p>
 */
@Service
@RequiredArgsConstructor
public class InitService {

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final RoleRepository roleRepository;
    private final AppModuleRepository appModuleRepository;
    private final ProjectService projectService;
    private final EnvironmentService environmentService;
    private final PermissionService permissionService;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    /** Identity + every screen the user may see + every project/environment they may work in. */
    public InitRes getInit(String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Long userId = authenticatedUser.getId();
        User user = EntityLookupUtil.findByIdOrThrow(userRepository, userId, "User");

        List<Long> roleIds = userRoleRepository.findRoles(userId).stream()
                .map(UserRole::getRoleId).distinct().toList();

        return InitRes.builder()
                .user(CurrentUserRes.builder()
                        .id(user.getId())
                        .username(user.getUsername())
                        .email(user.getEmail())
                        .systemRoles(roleIds.isEmpty() ? List.of() : roleRepository.findNamesByIds(roleIds))
                        .build())
                .modules(buildModules(permissionService.resolveGrants(userId)))
                .projects(buildProjects(userId))
                .build();
    }

    /**
     * The projects the user may open, each with the environments their membership reaches. An
     * administrator sees every live project, so this is the one place the list can be long - it is
     * still two strings and a handful of ids per project.
     */
    private List<ProjectInitRes> buildProjects(Long userId) {
        List<ProjectInitRes> result = new ArrayList<>();
        for (DropdownRes project : projectService.listAccessibleProjects(userId)) {
            result.add(ProjectInitRes.builder()
                    .id(project.getId())
                    .name(project.getName())
                    .environments(environmentService.listAccessibleOptions(project.getId(), userId))
                    .build());
        }
        return result;
    }

    /**
     * Joins module definitions to the user's grants, keeping only modules they actually hold an
     * action on. Modules with no grant are omitted entirely rather than returned with an empty
     * permission list - the frontend then never has to decide whether to render an empty screen.
     */
    private List<ModuleRes> buildModules(List<PermissionGrant> grants) {
        Map<String, Set<String>> actionsByModule = new LinkedHashMap<>();
        for (PermissionGrant grant : grants) {
            actionsByModule.computeIfAbsent(grant.getModuleCode(), k -> new TreeSet<>()).add(grant.getAction().name());
        }
        if (actionsByModule.isEmpty()) {
            return List.of();
        }

        List<ModuleRes> result = new ArrayList<>();
        for (AppModule module : appModuleRepository.findActive(null)) {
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
                    .scope(module.getScope().name())
                    .displayOrder(module.getDisplayOrder())
                    .permissions(List.copyOf(actions))
                    .build());
        }
        return result;
    }
}
