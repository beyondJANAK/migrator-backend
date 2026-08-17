package com.migrator.app.controller.connection;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.dto.req.connection.ConnectionFilterReq;
import com.migrator.app.dto.req.connection.ConnectionReq;
import com.migrator.app.dto.req.connection.ConnectionTestReq;
import com.migrator.app.service.connection.ConnectionService;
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
    @PreAuthorize("(#request.data.id == null and hasPermission(#projectId, 'CONNECTIONS', 'CREATE'))"
            + " or (#request.data.id != null and hasPermission(#projectId, 'CONNECTIONS', 'UPDATE'))")
    public ResponseEntity<GlobalApiRes<?>> saveConnection(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<ConnectionReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.saveConnection(projectId, request.getData(), urn),
                        Message.SAVE, "Connection"));
    }

    @PostMapping(GlobalApiConstants.Generic.PAGE)
    @PreAuthorize("hasPermission(#projectId, 'CONNECTIONS', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> listConnections(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<ConnectionFilterReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.listConnections(projectId, request.getData(), urn),
                        Message.SUCCESS, "Connections fetched"));
    }

    @GetMapping(GlobalApiConstants.Generic.FETCH_BY_ID)
    @PreAuthorize("hasPermission(#projectId, 'CONNECTIONS', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> getConnection(@PathVariable Long projectId, @PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.getConnectionById(projectId, id, urn),
                        Message.SUCCESS, "Connection fetched"));
    }

    /** Id/name pairs for one environment, for the migration profile pickers. */
    @GetMapping(GlobalApiConstants.Generic.DROPDOWN)
    @PreAuthorize("hasPermission(#projectId, 'CONNECTIONS', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> connectionOptions(@PathVariable Long projectId, @RequestParam Long environmentId, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.listConnectionOptions(projectId, environmentId, urn),
                        Message.SUCCESS, "Connections fetched"));
    }

    /**
     * Tests details that may not be saved yet. Gated on CREATE <i>or</i> UPDATE - it is the same
     * act whether the form is a new connection or an edit, and VIEW alone must not be able to make
     * the server dial arbitrary hosts.
     */
    @PostMapping(ApiConstants.Connection.TEST)
    @PreAuthorize("hasPermission(#projectId, 'CONNECTIONS', 'CREATE')"
            + " or hasPermission(#projectId, 'CONNECTIONS', 'UPDATE')")
    public ResponseEntity<GlobalApiRes<?>> testConnection(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<ConnectionTestReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.testConnection(projectId, request.getData(), urn),
                        Message.SUCCESS, "Connection tested"));
    }

    @PostMapping(GlobalApiConstants.Generic.TOGGLE)
    @PreAuthorize("hasPermission(#projectId, 'CONNECTIONS', 'UPDATE')")
    public ResponseEntity<GlobalApiRes<?>> toggleConnection(@PathVariable Long projectId, @PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.toggleConnection(projectId, id, urn),
                        Message.UPDATE, "Connection status"));
    }

    @PostMapping(GlobalApiConstants.Generic.DELETE)
    @PreAuthorize("hasPermission(#projectId, 'CONNECTIONS', 'DELETE')")
    public ResponseEntity<GlobalApiRes<?>> deleteConnection(@PathVariable Long projectId, @PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.deleteConnection(projectId, id, urn),
                        Message.DELETED, "Connection"));
    }

    /** Schema introspection - the input to table and column mapping in slice 5. */
    @GetMapping(ApiConstants.Connection.TABLES)
    @PreAuthorize("hasPermission(#projectId, 'CONNECTIONS', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> listTables(@PathVariable Long projectId, @PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.listTables(projectId, id, urn),
                        Message.SUCCESS, "Tables fetched"));
    }

    @GetMapping(ApiConstants.Connection.COLUMNS)
    @PreAuthorize("hasPermission(#projectId, 'CONNECTIONS', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> listColumns(@PathVariable Long projectId, @PathVariable Long id, @RequestParam String tableName, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        connectionService.listColumns(projectId, id, tableName, urn),
                        Message.SUCCESS, "Columns fetched"));
    }
}
