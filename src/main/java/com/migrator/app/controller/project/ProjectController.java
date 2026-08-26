package com.migrator.app.controller.project;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.req.SearchFilter;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.core.security.permission.RequiresSavePermission;
import com.migrator.app.dto.req.project.ProjectFilterReq;
import com.migrator.app.dto.req.project.ProjectMemberReq;
import com.migrator.app.dto.req.project.ProjectReq;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.project.ProjectService;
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
 * Project administration (Project_Requirement.md §2). Gated on the PROJECTS module, which is
 * SYSTEM-scope - managing the set of projects is an app-level act, unlike the PROJECT-scope modules
 * (environments, connections, migrations) that live inside one.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Project.PROJECTS_URL)
public class ProjectController extends BaseController {

    private final ProjectService projectService;

    @PostMapping
    @RequiresSavePermission(module = ModuleCode.PROJECTS)
    public ResponseEntity<GlobalApiRes<?>> saveProject(@Valid @RequestBody GlobalApiReq<ProjectReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.saveProject(request.getData()),
                        Message.SAVE, "Project"));
    }

    @PostMapping(GlobalApiConstants.Generic.PAGE)
    @RequiresPermission(module = ModuleCode.PROJECTS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> listProjects(@Valid @RequestBody GlobalApiReq<ProjectFilterReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.listProjects(request.getData()),
                        Message.SUCCESS, "Projects fetched"));
    }

    @PostMapping(ApiConstants.Project.PICKER)
    public ResponseEntity<GlobalApiRes<?>> pickProjects(@Valid @RequestBody GlobalApiReq<SearchFilter> request) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.pickProjects(request.getData()),
                        Message.SUCCESS, "Projects fetched"));
    }

    @GetMapping(GlobalApiConstants.Generic.FETCH_BY_ID)
    @RequiresPermission(module = ModuleCode.PROJECTS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> getProject(@PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.getProjectById(id),
                        Message.SUCCESS, "Project fetched"));
    }

    /** Archive / restore - a reversible toggle, not a delete. */
    @PostMapping(ApiConstants.Project.ARCHIVE)
    @RequiresPermission(module = ModuleCode.PROJECTS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> archiveProject(@PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.archiveProject(id),
                        Message.UPDATE, "Project status"));
    }

    @PostMapping(GlobalApiConstants.Generic.DELETE)
    @RequiresPermission(module = ModuleCode.PROJECTS, action = PermissionAction.DELETE)
    public ResponseEntity<GlobalApiRes<?>> deleteProject(@PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.deleteProject(id),
                        Message.DELETED, "Project"));
    }

    @GetMapping(ApiConstants.Project.MEMBERS)
    @RequiresPermission(module = ModuleCode.PROJECTS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> listMembers(@PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.listMembers(id),
                        Message.SUCCESS, "Members fetched"));
    }

    /** Adds a member or replaces the roles they hold in this project. */
    @PostMapping(ApiConstants.Project.MEMBERS)
    @RequiresPermission(module = ModuleCode.PROJECTS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> saveMember(@PathVariable Long id, @Valid @RequestBody GlobalApiReq<ProjectMemberReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.saveMember(id, request.getData()),
                        Message.UPDATE, "Project member"));
    }

    @PostMapping(ApiConstants.Project.REMOVE_MEMBER)
    @RequiresPermission(module = ModuleCode.PROJECTS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> removeMember(@PathVariable Long id, @PathVariable Long userId) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.removeMember(id, userId),
                        Message.DELETED, "Project member"));
    }
}
