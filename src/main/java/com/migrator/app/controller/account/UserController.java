package com.migrator.app.controller.account;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.core.security.permission.RequiresSavePermission;
import com.migrator.app.dto.req.account.ResetPasswordReq;
import com.migrator.app.dto.req.account.UserFilterReq;
import com.migrator.app.dto.req.account.UserReq;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.account.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin user management (Project_Requirement.md §1). Gated on the USERS module. */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.User.USERS_URL)
public class UserController extends BaseController {
    private final UserService userService;

    @PostMapping
    @RequiresSavePermission(module = ModuleCode.USERS)
    public ResponseEntity<GlobalApiRes<?>> saveUser(@Valid @RequestBody GlobalApiReq<UserReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        userService.saveUser(request.getData()),
                        Message.SAVE, "User"));
    }

    @PostMapping(GlobalApiConstants.Generic.PAGE)
    @RequiresPermission(module = ModuleCode.USERS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> listUsers(@Valid @RequestBody GlobalApiReq<UserFilterReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        userService.listUsers(request.getData()),
                        Message.SUCCESS, "Users fetched"));
    }

    /**
     * Id/name pairs for pickers. Also reachable with PROJECTS:UPDATE, since assigning users to a
     * project needs a user list without granting full access to the Users screen.
     */
    @GetMapping(GlobalApiConstants.Generic.DROPDOWN)
    @RequiresPermission(module = ModuleCode.USERS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> userOptions() {
        return ResponseEntity.ok(
                successResponse(
                        userService.getUserOptions(),
                        Message.SUCCESS, "Users fetched"));
    }

    @GetMapping(GlobalApiConstants.Generic.FETCH_BY_ID)
    @RequiresPermission(module = ModuleCode.USERS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> getUser(@PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        userService.getUserById(id),
                        Message.SUCCESS, "User fetched"));
    }

    /** Activate / deactivate. */
    @PostMapping(GlobalApiConstants.Generic.TOGGLE)
    @RequiresPermission(module = ModuleCode.USERS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> toggleUser(@PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        userService.toggleUser(id),
                        Message.UPDATE, "User status"));
    }

    @PostMapping(GlobalApiConstants.Generic.DELETE)
    @RequiresPermission(module = ModuleCode.USERS, action = PermissionAction.DELETE)
    public ResponseEntity<GlobalApiRes<?>> deleteUser(@PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        userService.deleteUser(id),
                        Message.DELETED, "User"));
    }

    @PostMapping(ApiConstants.User.RESET_PASSWORD)
    @RequiresPermission(module = ModuleCode.USERS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> resetPassword(@Valid @RequestBody GlobalApiReq<ResetPasswordReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        userService.resetPassword(request.getData()),
                        Message.UPDATE, "Password"));
    }
}
