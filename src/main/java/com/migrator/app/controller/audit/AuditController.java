package com.migrator.app.controller.audit;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.req.SearchFilter;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.dto.req.audit.AuditFilterReq;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.audit.AuditService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Audit.AUDIT_URL)
public class AuditController extends BaseController {

    private final AuditService auditService;

    /** POST for a read, like every paged list here: the filter set is larger than a query string. */
    @PostMapping(GlobalApiConstants.Generic.PAGE)
    @RequiresPermission(module = ModuleCode.AUDIT_LOGS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> list(@Valid @RequestBody GlobalApiReq<AuditFilterReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        auditService.list(request.getData()),
                        Message.SUCCESS, "Audit trail fetched"));
    }

    /** One entry with its before-and-after. The expensive half, so it is its own request. */
    @GetMapping(ApiConstants.Audit.DETAIL)
    @RequiresPermission(module = ModuleCode.AUDIT_LOGS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> detail(@PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        auditService.detail(id),
                        Message.SUCCESS, "Audit entry fetched"));
    }

    /** The tables that appear in the trail, for the screen's filter. */
    @GetMapping(ApiConstants.Audit.TABLES)
    @RequiresPermission(module = ModuleCode.AUDIT_LOGS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> tables() {
        return ResponseEntity.ok(
                successResponse(
                        auditService.auditedTables(),
                        Message.SUCCESS, "Tables fetched"));
    }

    /** Everybody who appears in the audit log, busiest first. */
    @PostMapping(ApiConstants.Audit.ACTORS)
    @RequiresPermission(module = ModuleCode.AUDIT_LOGS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> actors(@Valid @RequestBody GlobalApiReq<SearchFilter> request) {
        return ResponseEntity.ok(
                successResponse(
                        auditService.actors(request.getData()),
                        Message.SUCCESS, "Actors fetched"));
    }
}
