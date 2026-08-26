package com.migrator.app.service.account;

import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.req.SearchFilter;
import com.migrator.app.core.dto.res.PaginatedRes;
import com.migrator.app.core.utils.handler.PaginatedResHandler;
import com.migrator.app.mapper.rbac.RoleMapper;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceAlreadyExistsException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.dto.req.rbac.AssignRoleReq;
import com.migrator.app.dto.req.rbac.ModulePermissionReq;
import com.migrator.app.dto.req.rbac.RoleReq;
import com.migrator.app.dto.res.rbac.AppModuleRes;
import com.migrator.app.dto.res.rbac.ModulePermissionRes;
import com.migrator.app.dto.res.rbac.RoleRes;
import com.migrator.app.entity.rbac.AppModule;
import com.migrator.app.entity.rbac.Role;
import com.migrator.app.entity.rbac.RolePermission;
import com.migrator.app.entity.rbac.UserRole;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.repo.account.UserRepository;
import com.migrator.app.repo.rbac.AppModuleRepository;
import com.migrator.app.repo.rbac.RolePermissionRepository;
import com.migrator.app.repo.rbac.RoleRepository;
import com.migrator.app.repo.rbac.UserRoleRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Admin management of dynamic roles, their module grants, and user assignments. */
@Service
@RequiredArgsConstructor
public class RoleService {

    private final RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final AppModuleRepository appModuleRepository;
    private final UserRoleRepository userRoleRepository;
    private final UserRepository userRepository;
    private final PermissionService permissionService;
    private final RoleMapper roleMapper;
    private final String className = this.getClass().getName();

    /** Save or update a role and replace its grant set in one call (id null = create). */
    @Transactional
    public Long saveRole(RoleReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);

        roleRepository.findByName(req.getName()).ifPresent(existing -> {
            if (!existing.getId().equals(req.getId())) {
                throw new ResourceAlreadyExistsException("A role with this name already exists.");
            }
        });
        roleRepository.findByCode(req.getCode()).ifPresent(existing -> {
            if (!existing.getId().equals(req.getId())) {
                throw new ResourceAlreadyExistsException("A role with this code already exists.");
            }
        });

        Role role = EntityLookupUtil.findByIdOrNew(roleRepository, req.getId(), Role::new, "Role");
        if (req.getId() == null) {
            // Code is set once. Anything referencing a role by code (seeders, integrations) would
            // silently break if an edit could change it.
            role.setCode(req.getCode());
        }
        role.setName(req.getName());
        role.setDescription(req.getDescription());
        roleRepository.save(role);

        // A system role always holds every permission - the seeder re-grants the full set on each
        // startup, and its grants are not editable here. Without this, an administrator could strip
        // their own role's permissions and lock every admin out of the app until a restart.
        // Name and description remain editable.
        if (!role.isSystem()) {
            replaceGrants(role.getId(), req.getPermissions());
        }

        // Grants changed - any user holding this role must re-resolve on their next request.
        permissionService.evictAll();
        return role.getId();
    }

    public RoleRes getRoleById(Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Role role = EntityLookupUtil.findInactiveByIdOrThrow(roleRepository, id, "Role");
        return toRes(role, rolePermissionRepository.findActiveByRole(id));
    }

    public PaginatedRes<RoleRes> pageRoles(SearchFilter req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return PaginatedResHandler.getPaginatedData(roleMapper.getRoles(
                req.getSearchValue() == null ? "" : req.getSearchValue().trim(), req.getPagination()));
    }

    public List<RoleRes> listRoles() {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return roleRepository.findAll().stream()
                .map(role -> toRes(role, rolePermissionRepository.findActiveByRole(role.getId())))
                .toList();
    }

    /**
     * Module catalogue for the permission matrix - on the role screen, and on the project access
     * dialog, which renders the same grid over the PROJECT-scope rows.
     */
    public List<AppModuleRes> listModules() {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return appModuleRepository.findActive(null).stream()
                .map(m -> AppModuleRes.builder()
                        .id(m.getId())
                        .code(m.getCode())
                        .name(m.getName())
                        .route(m.getRoute())
                        .icon(m.getIcon())
                        .scope(m.getScope().name())
                        .parentCode(m.getParentCode())
                        .displayOrder(m.getDisplayOrder())
                        .build())
                .toList();
    }

    @Transactional
    public Long toggleRole(Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Role role = EntityLookupUtil.findInactiveByIdOrThrow(roleRepository, id, "Role");
        assertNotSystemRole(role, "deactivated");
        role.setActive(!role.isActive());
        roleRepository.save(role);
        permissionService.evictAll();
        return role.getId();
    }

    @Transactional
    public Boolean deleteRole(Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Role role = EntityLookupUtil.findByIdOrThrow(roleRepository, id, "Role");
        assertNotSystemRole(role, "deleted");
        if (userRoleRepository.isRoleAssigned(id)) {
            throw new BadRequestException("This role is still assigned to one or more users.");
        }
        roleRepository.deleteById(id);
        permissionService.evictAll();
        return true;
    }

    /**
     * Replaces a user's app-wide roles. A role describes what someone is across the installation;
     * what they may do inside one project is granted separately, as permissions, by
     * {@code ProjectService#saveMember}.
     */
    @Transactional
    public Long assignRoles(AssignRoleReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        EntityLookupUtil.existsByIdOrThrow(userRepository, req.getUserId(), "User");

        for (Long roleId : req.getRoleIds()) {
            EntityLookupUtil.existsByIdOrThrow(roleRepository, roleId, "Role");
        }

        // Bulk delete first so it flushes before the re-inserts (BACKEND_PROJECT_PATTERN.md §25).
        userRoleRepository.deleteAllByUser(req.getUserId());

        List<UserRole> assignments = req.getRoleIds().stream().distinct()
                .map(roleId -> UserRole.builder()
                        .userId(req.getUserId())
                        .roleId(roleId)
                        .build())
                .toList();
        userRoleRepository.saveAll(assignments);

        permissionService.evictUser(req.getUserId());
        return req.getUserId();
    }

    /** Wipes and rewrites a role's grants; the request carries the complete desired set. */
    private void replaceGrants(Long roleId, List<ModulePermissionReq> requested) {
        rolePermissionRepository.deleteByRoleId(roleId);
        if (requested == null || requested.isEmpty()) {
            return;
        }

        List<RolePermission> grants = new ArrayList<>();
        for (ModulePermissionReq entry : requested) {
            AppModule module = appModuleRepository.findByCode(entry.getModuleCode())
                    .orElseThrow(() -> new ResourceNotFoundException("Module " + entry.getModuleCode() + " not found."));

            // Distinct guards the (role, module, action) unique constraint against a duplicated
            // action in the request body.
            for (PermissionAction action : entry.getActions().stream().distinct().toList()) {
                grants.add(RolePermission.builder()
                        .roleId(roleId)
                        .moduleId(module.getId())
                        .action(action)
                        .build());
            }
        }
        rolePermissionRepository.saveAll(grants);
    }

    private RoleRes toRes(Role role, List<RolePermission> grants) {
        Map<Long, Set<String>> actionsByModuleId = new LinkedHashMap<>();
        for (RolePermission grant : grants) {
            actionsByModuleId.computeIfAbsent(grant.getModuleId(), k -> new TreeSet<>()).add(grant.getAction().name());
        }

        List<ModulePermissionRes> permissions = new ArrayList<>();
        if (!actionsByModuleId.isEmpty()) {
            for (AppModule module : appModuleRepository.findAllById(actionsByModuleId.keySet())) {
                permissions.add(ModulePermissionRes.builder()
                        .moduleId(module.getId())
                        .moduleCode(module.getCode())
                        .moduleName(module.getName())
                        .actions(List.copyOf(actionsByModuleId.get(module.getId())))
                        .build());
            }
        }

        return RoleRes.builder()
                .id(role.getId())
                .code(role.getCode())
                .name(role.getName())
                .description(role.getDescription())
                .system(role.isSystem())
                .isActive(role.isActive())
                .permissions(permissions)
                .build();
    }

    /** Seeded roles stay intact - deleting the bootstrap admin role would lock everyone out. */
    private void assertNotSystemRole(Role role, String verb) {
        if (role.isSystem()) {
            throw new BadRequestException("System roles cannot be " + verb + ".");
        }
    }
}
