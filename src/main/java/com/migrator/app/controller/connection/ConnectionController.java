package com.migrator.app.controller.connection;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.core.security.permission.RequiresSavePermission;
import com.migrator.app.dto.req.connection.ConnectionFilterReq;
import com.migrator.app.dto.req.connection.ConnectionReq;
import com.migrator.app.dto.req.connection.ConnectionTestReq;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.connection.ConnectionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Database connection administration (Project_Requirement.md §4). Gated on the CONNECTIONS module
 * within the project in the path; the service narrows further to the environments the caller is
 * assigned to, which the annotation cannot see.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Connection.CONNECTIONS_URL)
public class ConnectionController extends BaseController {

    private final ConnectionService connectionService;

    @PostMapping
    @RequiresSavePermission(module = ModuleCode.CONNECTIONS, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> saveConnection(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<ConnectionReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.saveConnection(projectId, request.getData()),
                        Message.SAVE, "Connection"));
    }

    @PostMapping(GlobalApiConstants.Generic.PAGE)
    @RequiresPermission(module = ModuleCode.CONNECTIONS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> listConnections(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<ConnectionFilterReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.listConnections(projectId, request.getData()),
                        Message.SUCCESS, "Connections fetched"));
    }

    @GetMapping(GlobalApiConstants.Generic.FETCH_BY_ID)
    @RequiresPermission(module = ModuleCode.CONNECTIONS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> getConnection(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.getConnectionById(projectId, id),
                        Message.SUCCESS, "Connection fetched"));
    }

    /** Id/name pairs for one environment, for the migration profile pickers. */
    @GetMapping(GlobalApiConstants.Generic.DROPDOWN)
    @RequiresPermission(module = ModuleCode.CONNECTIONS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> connectionOptions(@PathVariable Long projectId, @RequestParam Long environmentId) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.listConnectionOptions(projectId, environmentId),
                        Message.SUCCESS, "Connections fetched"));
    }

    /**
     * Tests details that may not be saved yet. Gated on CREATE <i>or</i> UPDATE - it is the same
     * act whether the form is a new connection or an edit, and VIEW alone must not be able to make
     * the server dial arbitrary hosts.
     */
    @PostMapping(ApiConstants.Connection.TEST)
    @RequiresPermission(module = ModuleCode.CONNECTIONS, project = "#projectId",
            action = {PermissionAction.CREATE, PermissionAction.UPDATE})
    public ResponseEntity<GlobalApiRes<?>> testConnection(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<ConnectionTestReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.testConnection(projectId, request.getData()),
                        Message.SUCCESS, "Connection tested"));
    }

    @PostMapping(GlobalApiConstants.Generic.TOGGLE)
    @RequiresPermission(module = ModuleCode.CONNECTIONS, action = PermissionAction.UPDATE, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> toggleConnection(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.toggleConnection(projectId, id),
                        Message.UPDATE, "Connection status"));
    }

    @PostMapping(GlobalApiConstants.Generic.DELETE)
    @RequiresPermission(module = ModuleCode.CONNECTIONS, action = PermissionAction.DELETE, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> deleteConnection(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.deleteConnection(projectId, id),
                        Message.DELETED, "Connection"));
    }

    /** Schema introspection - the input to table and column mapping in slice 5. */
    @GetMapping(ApiConstants.Connection.TABLES)
    @RequiresPermission(module = ModuleCode.CONNECTIONS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> listTables(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.listTables(projectId, id),
                        Message.SUCCESS, "Tables fetched"));
    }

    @GetMapping(ApiConstants.Connection.COLUMNS)
    @RequiresPermission(module = ModuleCode.CONNECTIONS, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> listColumns(@PathVariable Long projectId, @PathVariable Long id, @RequestParam String tableName) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.listColumns(projectId, id, tableName),
                        Message.SUCCESS, "Columns fetched"));
    }
}
