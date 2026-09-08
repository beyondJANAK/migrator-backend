package com.migrator.app.controller.audit;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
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

/**
 * The audit trail (Project_Requirement.md §23).
 *
 * <p>Every endpoint is {@code AUDIT_LOGS:VIEW} and every endpoint is a read. There is no write here
 * and there cannot be one: {@code audit_logs} is immutable by database trigger, so a controller that
 * offered an edit would be offering something the database refuses.</p>
 *
 * <p>{@code AUDIT_LOGS} is SYSTEM-scoped, so this grant is installation-wide by definition — it is
 * the one screen where "sees everything" is the correct answer, and it is a permission an
 * administrator hands out deliberately rather than one anybody gets by default.</p>
 */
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

    /** Everybody who appears in it, busiest first. */
    @GetMapping(ApiConstants.Audit.ACTORS)
    @RequiresPermission(module = ModuleCode.AUDIT_LOGS, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> actors() {
        return ResponseEntity.ok(
                successResponse(
                        auditService.actors(),
                        Message.SUCCESS, "Actors fetched"));
    }
}
