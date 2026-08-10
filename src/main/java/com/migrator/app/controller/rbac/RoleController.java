package com.migrator.app.controller.rbac;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.constants.ModuleCodes;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.dto.req.rbac.AssignRoleReq;
import com.migrator.app.dto.req.rbac.RoleReq;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.rbac.RoleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Role and permission administration. Every endpoint is gated on the ROLES module. */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Role.ROLES_URL)
public class RoleController extends BaseController {

    private final RoleService roleService;

    @PostMapping
    @RequiresPermission(module = ModuleCodes.ROLES, action = PermissionAction.CREATE)
    public ResponseEntity<GlobalApiRes<?>> saveRole(
            @Valid @RequestBody GlobalApiReq<RoleReq> request,
            @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(successResponse(roleService.saveRole(request.getData(), urn), Message.SAVE, "Role"));
    }

    @GetMapping(ApiConstants.Role.LIST)
    @RequiresPermission(module = ModuleCodes.ROLES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> listRoles(
            @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(successResponse(roleService.listRoles(urn), Message.SUCCESS, "Roles fetched"));
    }

    /** Module catalogue backing the permission matrix on the role form. */
    @GetMapping(ApiConstants.Role.MODULES)
    @RequiresPermission(module = ModuleCodes.ROLES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> listModules(
            @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(successResponse(roleService.listModules(urn), Message.SUCCESS, "Modules fetched"));
    }

    @GetMapping(GlobalApiConstants.Generic.FETCH_BY_ID)
    @RequiresPermission(module = ModuleCodes.ROLES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> getRole(
            @PathVariable Long id,
            @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(successResponse(roleService.getRoleById(id, urn), Message.SUCCESS, "Role fetched"));
    }

    @PostMapping(GlobalApiConstants.Generic.TOGGLE)
    @RequiresPermission(module = ModuleCodes.ROLES, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> toggleRole(
            @PathVariable Long id,
            @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(successResponse(roleService.toggleRole(id, urn), Message.UPDATE, "Role status"));
    }

    @PostMapping(GlobalApiConstants.Generic.DELETE)
    @RequiresPermission(module = ModuleCodes.ROLES, action = PermissionAction.DELETE)
    public ResponseEntity<GlobalApiRes<?>> deleteRole(
            @PathVariable Long id,
            @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(successResponse(roleService.deleteRole(id, urn), Message.DELETED, "Role"));
    }

    /**
     * Assigns roles to a user for one scope. Gated on USERS rather than ROLES - it changes who a
     * user is, not what a role means.
     */
    @PostMapping(ApiConstants.Role.ASSIGN)
    @RequiresPermission(module = ModuleCodes.USERS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> assignRoles(
            @Valid @RequestBody GlobalApiReq<AssignRoleReq> request,
            @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(roleService.assignRoles(request.getData(), urn), Message.UPDATE, "User roles"));
    }
}
