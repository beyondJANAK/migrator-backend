package com.migrator.app.controller.account;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.dto.req.account.ResetPasswordReq;
import com.migrator.app.dto.req.account.UserFilterReq;
import com.migrator.app.dto.req.account.UserReq;
import com.migrator.app.service.account.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin user management (Project_Requirement.md §1). Gated on the USERS module. */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.User.USERS_URL)
public class UserController extends BaseController {
    private final UserService userService;

    @PostMapping
    @PreAuthorize("(#request.data.id == null and hasPermission('USERS', 'CREATE'))" + " or (#request.data.id != null and hasPermission('USERS', 'UPDATE'))")
    public ResponseEntity<GlobalApiRes<?>> saveUser(@Valid @RequestBody GlobalApiReq<UserReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        userService.saveUser(request.getData(), urn),
                        Message.SAVE, "User"));
    }

    @PostMapping(GlobalApiConstants.Generic.PAGE)
    @PreAuthorize("hasPermission('USERS', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> listUsers(@Valid @RequestBody GlobalApiReq<UserFilterReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        userService.listUsers(request.getData(), urn),
                        Message.SUCCESS, "Users fetched"));
    }

    /**
     * Id/name pairs for pickers. Also reachable with PROJECTS:UPDATE, since assigning users to a
     * project needs a user list without granting full access to the Users screen.
     */
    @GetMapping(GlobalApiConstants.Generic.DROPDOWN)
    @PreAuthorize("hasPermission('USERS', 'VIEW') or hasPermission('PROJECTS', 'UPDATE')")
    public ResponseEntity<GlobalApiRes<?>> userOptions(@RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        userService.getUserOptions(urn),
                        Message.SUCCESS, "Users fetched"));
    }

    @GetMapping(GlobalApiConstants.Generic.FETCH_BY_ID)
    @PreAuthorize("hasPermission('USERS', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> getUser(@PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(userService.getUserById(id, urn),
                        Message.SUCCESS, "User fetched"));
    }

    /** Activate / deactivate. */
    @PostMapping(GlobalApiConstants.Generic.TOGGLE)
    @PreAuthorize("hasPermission('USERS', 'UPDATE')")
    public ResponseEntity<GlobalApiRes<?>> toggleUser(@PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(userService.toggleUser(id, urn),
                        Message.UPDATE, "User status"));
    }

    @PostMapping(GlobalApiConstants.Generic.DELETE)
    @PreAuthorize("hasPermission('USERS', 'DELETE')")
    public ResponseEntity<GlobalApiRes<?>> deleteUser(@PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        userService.deleteUser(id, urn),
                        Message.DELETED, "User"));
    }

    @PostMapping(ApiConstants.User.RESET_PASSWORD)
    @PreAuthorize("hasPermission('USERS', 'UPDATE')")
    public ResponseEntity<GlobalApiRes<?>> resetPassword(@Valid @RequestBody GlobalApiReq<ResetPasswordReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        userService.resetPassword(request.getData(), urn),
                        Message.UPDATE, "Password"));
    }
}
