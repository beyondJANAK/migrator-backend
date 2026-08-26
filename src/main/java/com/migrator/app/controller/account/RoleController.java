package com.migrator.app.controller.account;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.req.SearchFilter;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.core.security.permission.RequiresSavePermission;
import com.migrator.app.dto.req.rbac.AssignRoleReq;
import com.migrator.app.dto.req.rbac.RoleReq;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.account.RoleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Role and permission administration. Every endpoint is gated on the ROLES module. */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Role.ROLES_URL)
public class RoleController extends BaseController {

    private final RoleService roleService;

    @PostMapping
    @RequiresSavePermission(module = ModuleCode.ROLES)
    public ResponseEntity<GlobalApiRes<?>> saveRole(@Valid @RequestBody GlobalApiReq<RoleReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        roleService.saveRole(request.getData()),
                        Message.SAVE, "Role"));
    }

    @PostMapping(ApiConstants.Role.PAGE)
    @RequiresPermission(module = ModuleCode.ROLES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> pageRoles(@Valid @RequestBody GlobalApiReq<SearchFilter> request) {
        return ResponseEntity.ok(
                successResponse(
                        roleService.pageRoles(request.getData()),
                        Message.SUCCESS, "Roles fetched"));
    }

    @GetMapping(ApiConstants.Role.LIST)
    @RequiresPermission(module = ModuleCode.ROLES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> listRoles() {
        return ResponseEntity.ok(
                successResponse(
                        roleService.listRoles(),
                        Message.SUCCESS, "Roles fetched"));
    }

    /**
     * Module catalogue backing the permission matrix. Also reachable with PROJECTS:UPDATE: granting
     * a member access needs the PROJECT-scope module list, and that must not require handing the
     * Roles screen out with it.
     */
    @GetMapping(ApiConstants.Role.MODULES)
    @RequiresPermission(module = ModuleCode.ROLES, action = PermissionAction.VIEW, orProjectAdmin = true)
    public ResponseEntity<GlobalApiRes<?>> listModules() {
        return ResponseEntity.ok(
                successResponse(
                        roleService.listModules(),
                        Message.SUCCESS, "Modules fetched"));
    }

    @GetMapping(GlobalApiConstants.Generic.FETCH_BY_ID)
    @RequiresPermission(module = ModuleCode.ROLES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> getRole(@PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        roleService.getRoleById(id),
                        Message.SUCCESS, "Role fetched"));
    }

    @PostMapping(GlobalApiConstants.Generic.TOGGLE)
    @RequiresPermission(module = ModuleCode.ROLES, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> toggleRole(@PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        roleService.toggleRole(id),
                        Message.UPDATE, "Role status"));
    }

    @PostMapping(GlobalApiConstants.Generic.DELETE)
    @RequiresPermission(module = ModuleCode.ROLES, action = PermissionAction.DELETE)
    public ResponseEntity<GlobalApiRes<?>> deleteRole(@PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        roleService.deleteRole(id),
                        Message.DELETED, "Role"));
    }

    /**
     * Assigns roles to a user for one scope. Gated on USERS rather than ROLES - it changes who a
     * user is, not what a role means.
     */
    @PostMapping(ApiConstants.Role.ASSIGN)
    @RequiresPermission(module = ModuleCode.USERS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> assignRoles(@Valid @RequestBody GlobalApiReq<AssignRoleReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        roleService.assignRoles(request.getData()),
                        Message.UPDATE, "User roles"));
    }
}
