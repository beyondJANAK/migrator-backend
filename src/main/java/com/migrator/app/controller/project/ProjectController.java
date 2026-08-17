package com.migrator.app.controller.project;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.dto.req.project.ProjectFilterReq;
import com.migrator.app.dto.req.project.ProjectMemberReq;
import com.migrator.app.dto.req.project.ProjectReq;
import com.migrator.app.service.project.ProjectService;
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
    @PreAuthorize("(#request.data.id == null and hasPermission('PROJECTS', 'CREATE'))"
            + " or (#request.data.id != null and hasPermission('PROJECTS', 'UPDATE'))")
    public ResponseEntity<GlobalApiRes<?>> saveProject(@Valid @RequestBody GlobalApiReq<ProjectReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.saveProject(request.getData(), urn),
                        Message.SAVE, "Project"));
    }

    @PostMapping(GlobalApiConstants.Generic.PAGE)
    @PreAuthorize("hasPermission('PROJECTS', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> listProjects(@Valid @RequestBody GlobalApiReq<ProjectFilterReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.listProjects(request.getData(), urn),
                        Message.SUCCESS, "Projects fetched"));
    }

    @GetMapping(GlobalApiConstants.Generic.FETCH_BY_ID)
    @PreAuthorize("hasPermission('PROJECTS', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> getProject(@PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.getProjectById(id, urn),
                        Message.SUCCESS, "Project fetched"));
    }

    /** Archive / restore - a reversible toggle, not a delete. */
    @PostMapping(ApiConstants.Project.ARCHIVE)
    @PreAuthorize("hasPermission('PROJECTS', 'UPDATE')")
    public ResponseEntity<GlobalApiRes<?>> archiveProject(@PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.archiveProject(id, urn),
                        Message.UPDATE, "Project status"));
    }

    @PostMapping(GlobalApiConstants.Generic.DELETE)
    @PreAuthorize("hasPermission('PROJECTS', 'DELETE')")
    public ResponseEntity<GlobalApiRes<?>> deleteProject(@PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.deleteProject(id, urn),
                        Message.DELETED, "Project"));
    }

    @GetMapping(ApiConstants.Project.MEMBERS)
    @PreAuthorize("hasPermission('PROJECTS', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> listMembers(@PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.listMembers(id, urn),
                        Message.SUCCESS, "Members fetched"));
    }

    /** Adds a member or replaces the roles they hold in this project. */
    @PostMapping(ApiConstants.Project.MEMBERS)
    @PreAuthorize("hasPermission('PROJECTS', 'UPDATE')")
    public ResponseEntity<GlobalApiRes<?>> saveMember(@PathVariable Long id, @Valid @RequestBody GlobalApiReq<ProjectMemberReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.saveMember(id, request.getData(), urn),
                        Message.UPDATE, "Project member"));
    }

    @PostMapping(ApiConstants.Project.REMOVE_MEMBER)
    @PreAuthorize("hasPermission('PROJECTS', 'UPDATE')")
    public ResponseEntity<GlobalApiRes<?>> removeMember(@PathVariable Long id, @PathVariable Long userId, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        projectService.removeMember(id, userId, urn),
                        Message.DELETED, "Project member"));
    }
}
