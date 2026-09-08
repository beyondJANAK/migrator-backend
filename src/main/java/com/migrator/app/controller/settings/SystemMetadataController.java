package com.migrator.app.controller.settings;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.dto.req.settings.SystemMetadataReq;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.settings.SystemMetadataService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * What this system calls itself (Project_Requirement.md §18).
 *
 * <p><b>The read is deliberately ungated.</b> The sidebar renders this name and logo on every page,
 * and every report export carries it — so requiring a settings permission to read it would mean
 * anyone who can see any screen also had to be granted the settings module. What is protected is
 * <em>changing</em> it, which is the action with consequences.</p>
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Settings.METADATA_URL)
public class SystemMetadataController extends BaseController {

    private final SystemMetadataService systemMetadataService;

    /** The system's identity, logo included. Any signed-in user — the shell renders it. */
    @GetMapping
    public ResponseEntity<GlobalApiRes<?>> get() {
        return ResponseEntity.ok(
                successResponse(
                        systemMetadataService.get(),
                        Message.SUCCESS, "System metadata"));
    }

    @PostMapping
    @RequiresPermission(module = ModuleCode.SETTINGS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> save(@Valid @RequestBody GlobalApiReq<SystemMetadataReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        systemMetadataService.save(request.getData()),
                        Message.SAVE, "System metadata"));
    }

    @PostMapping(value = ApiConstants.Settings.LOGO, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermission(module = ModuleCode.SETTINGS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> uploadLogo(@RequestPart("file") MultipartFile file) {
        return ResponseEntity.ok(
                successResponse(
                        systemMetadataService.uploadLogo(file),
                        Message.SAVE, "Logo"));
    }

    @DeleteMapping(ApiConstants.Settings.LOGO)
    @RequiresPermission(module = ModuleCode.SETTINGS, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> removeLogo() {
        return ResponseEntity.ok(
                successResponse(
                        systemMetadataService.removeLogo(),
                        Message.DELETED, "Logo"));
    }
}
