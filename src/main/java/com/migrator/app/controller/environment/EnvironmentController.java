package com.migrator.app.controller.environment;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.req.SearchFilter;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.core.security.permission.RequiresSavePermission;
import com.migrator.app.dto.req.environment.EnvironmentOrderReq;
import com.migrator.app.dto.req.environment.EnvironmentReq;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.environment.EnvironmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Environment administration (Project_Requirement.md §3). Gated on the ENVIRONMENTS module, which
 * is PROJECT-scope: the guard resolves the caller's permissions <i>within the project in the
 * path</i>, so access to one project's environments says nothing about another's.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Environment.ENVIRONMENTS_URL)
public class EnvironmentController extends BaseController {

    private final EnvironmentService environmentService;

    @PostMapping
    @RequiresSavePermission(module = ModuleCode.ENVIRONMENTS, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> saveEnvironment(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<EnvironmentReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        environmentService.saveEnvironment(projectId, request.getData()),
                        Message.SAVE, "Environment"));
    }

    /** A project's environments are a small, ordered set, so this is a plain list, not a page. */
    @GetMapping
    @RequiresPermission(module = ModuleCode.ENVIRONMENTS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> listEnvironments(@PathVariable Long projectId) {
        return ResponseEntity.ok(
                successResponse(
                        environmentService.listEnvironments(projectId),
                        Message.SUCCESS, "Environments fetched"));
    }

    /**
     * Id/name pairs for pickers. Also reachable with PROJECTS:UPDATE, because choosing which
     * environment to confine a member's access to needs the list without granting the caller
     * access to the environments themselves.
     */
    @GetMapping(GlobalApiConstants.Generic.DROPDOWN)
    @RequiresPermission(module = ModuleCode.ENVIRONMENTS, action = PermissionAction.VIEW, project = "#projectId", orProjectAdmin = true)
    public ResponseEntity<GlobalApiRes<?>> environmentOptions(@PathVariable Long projectId) {
        return ResponseEntity.ok(
                successResponse(
                        environmentService.listEnvironmentOptions(projectId),
                        Message.SUCCESS, "Environments fetched"));
    }

    @PostMapping(ApiConstants.Environment.PICKER)
    @RequiresPermission(module = ModuleCode.ENVIRONMENTS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> pickEnvironments(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<SearchFilter> request) {
        return ResponseEntity.ok(
                successResponse(
                        environmentService.pickEnvironments(projectId, request.getData()),
                        Message.SUCCESS, "Environments fetched"));
    }

    @GetMapping(GlobalApiConstants.Generic.FETCH_BY_ID)
    @RequiresPermission(module = ModuleCode.ENVIRONMENTS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> getEnvironment(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        environmentService.getEnvironmentById(projectId, id),
                        Message.SUCCESS, "Environment fetched"));
    }

    /** Enable / disable - reversible, and not a delete. */
    @PostMapping(GlobalApiConstants.Generic.TOGGLE)
    @RequiresPermission(module = ModuleCode.ENVIRONMENTS, action = PermissionAction.UPDATE, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> toggleEnvironment(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        environmentService.toggleEnvironment(projectId, id),
                        Message.UPDATE, "Environment status"));
    }

    @PostMapping(ApiConstants.Environment.REORDER)
    @RequiresPermission(module = ModuleCode.ENVIRONMENTS, action = PermissionAction.UPDATE, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> reorderEnvironments(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<EnvironmentOrderReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        environmentService.reorderEnvironments(projectId, request.getData()),
                        Message.UPDATE, "Environment order"));
    }

    @PostMapping(GlobalApiConstants.Generic.DELETE)
    @RequiresPermission(module = ModuleCode.ENVIRONMENTS, action = PermissionAction.DELETE, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> deleteEnvironment(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        environmentService.deleteEnvironment(projectId, id),
                        Message.DELETED, "Environment"));
    }
}
