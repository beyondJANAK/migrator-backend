package com.migrator.app.controller.connection;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.mapper.connection.ConnectionCheckMapper;
import com.migrator.app.service.connection.ConnectionCheckService;
import com.migrator.app.service.connection.ConnectionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Connection.CONNECTIONS_URL)
public class ConnectionHealthController extends BaseController {
    private final ConnectionService connections;
    private final ConnectionCheckService service;
    private final ConnectionCheckMapper checks;
    private final AuthenticatedUser user;

    @GetMapping("/{id}/health-checks")
    @RequiresPermission(module = ModuleCode.CONNECTIONS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> recent(@PathVariable Long projectId, @PathVariable Long id) {
        connections.requireReachableConnection(projectId, id);
        return ResponseEntity.ok(successResponse(checks.recent(id), Message.SUCCESS, "Connection checks"));
    }

    @GetMapping("/{id}/health-summary")
    @RequiresPermission(module = ModuleCode.CONNECTIONS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> summary(@PathVariable Long projectId, @PathVariable Long id) {
        connections.requireReachableConnection(projectId, id);
        return ResponseEntity.ok(successResponse(checks.summary(id), Message.SUCCESS, "Connection health"));
    }

    @PostMapping("/{id}/health-checks")
    @RequiresPermission(module = ModuleCode.CONNECTIONS, action = {PermissionAction.CREATE, PermissionAction.UPDATE})
    public ResponseEntity<GlobalApiRes<?>> check(@PathVariable Long projectId, @PathVariable Long id) {
        connections.requireUsableConnection(projectId, id);
        return ResponseEntity.ok(successResponse(service.checkSaved(id, "MANUAL", user.getId()), Message.SUCCESS, "Connection checked"));
    }
}
