package com.migrator.app.controller.profile;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.req.IDRequest;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.core.security.permission.RequiresSavePermission;
import com.migrator.app.dto.req.profile.ColumnMappingsReq;
import com.migrator.app.dto.req.profile.ProfileFilterReq;
import com.migrator.app.dto.req.profile.ProfileReq;
import com.migrator.app.dto.req.profile.TableMappingsReq;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.profile.MappingService;
import com.migrator.app.service.profile.ProfileService;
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

@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Profile.PROFILES_URL)
public class ProfileController extends BaseController {

    private final ProfileService profileService;
    private final MappingService mappingService;

    @PostMapping
    @RequiresSavePermission(module = ModuleCode.MIGRATION_PROFILES)
    public ResponseEntity<GlobalApiRes<?>> saveProfile(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<ProfileReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.saveProfile(projectId, request.getData()),
                        Message.SAVE, "Migration profile"));
    }

    @PostMapping(GlobalApiConstants.Generic.PAGE)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> listProfiles(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<ProfileFilterReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.listProfiles(projectId, request.getData()),
                        Message.SUCCESS, "Migration profiles fetched"));
    }

    @GetMapping(GlobalApiConstants.Generic.FETCH_BY_ID)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> getProfile(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.getProfileDetail(projectId, id),
                        Message.SUCCESS, "Migration profile fetched"));
    }

    @GetMapping(ApiConstants.Profile.ACTIVATION_BLOCKERS)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> activationBlockers(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(successResponse(profileService.getActivationBlockers(projectId, id),
                Message.SUCCESS, "Activation blockers fetched"));
    }

    /** Runnable profiles only, for the migration launcher in later slices. */
    @GetMapping(GlobalApiConstants.Generic.DROPDOWN)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> profileOptions(@PathVariable Long projectId) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.listProfileOptions(projectId),
                        Message.SUCCESS, "Migration profiles fetched"));
    }

    @PostMapping(ApiConstants.Profile.DUPLICATE)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.CREATE)
    public ResponseEntity<GlobalApiRes<?>> duplicateProfile(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.duplicateProfile(projectId, id),
                        Message.SAVE, "Migration profile"));
    }

    @PostMapping(GlobalApiConstants.Generic.TOGGLE)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> toggleProfile(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.toggleProfile(projectId, id),
                        Message.UPDATE, "Migration profile status"));
    }

    @PostMapping(GlobalApiConstants.Generic.DELETE)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.DELETE)
    public ResponseEntity<GlobalApiRes<?>> deleteProfile(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.deleteProfile(projectId, id),
                        Message.DELETED, "Migration profile"));
    }

    @GetMapping(ApiConstants.Profile.SOURCE_TABLES)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> sourceTables(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.listSourceTables(projectId, id),
                        Message.SUCCESS, "Tables fetched"));
    }

    @GetMapping(ApiConstants.Profile.DESTINATION_TABLES)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> destinationTables(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.listDestinationTables(projectId, id),
                        Message.SUCCESS, "Tables fetched"));
    }

    @GetMapping(ApiConstants.Profile.SOURCE_COLUMNS)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> sourceColumns(@PathVariable Long projectId, @PathVariable Long id, @RequestParam String tableName) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.listSourceColumns(projectId, id, tableName),
                        Message.SUCCESS, "Columns fetched"));
    }

    @GetMapping(ApiConstants.Profile.DESTINATION_COLUMNS)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> destinationColumns(@PathVariable Long projectId, @PathVariable Long id, @RequestParam String tableName) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.listDestinationColumns(projectId, id, tableName),
                        Message.SUCCESS, "Columns fetched"));
    }

    @GetMapping(ApiConstants.Profile.TABLE_MAPPINGS)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> listTableMappings(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        mappingService.listTableMappings(projectId, id),
                        Message.SUCCESS, "Table mappings fetched"));
    }

    @PostMapping(ApiConstants.Profile.TABLE_MAPPINGS)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> saveTableMappings(@PathVariable Long projectId, @PathVariable Long id, @Valid @RequestBody GlobalApiReq<TableMappingsReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        mappingService.saveTableMappings(projectId, id, request.getData()),
                        Message.SAVE, "Table mappings"));
    }

    @GetMapping(ApiConstants.Profile.SUGGEST_TABLE_MAPPINGS)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> suggestTableMappings(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        mappingService.suggestTableMappings(projectId, id),
                        Message.SUCCESS, "Suggestions ready"));
    }

    @PostMapping(ApiConstants.Profile.DELETE_TABLE_MAPPING)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> deleteTableMapping(@PathVariable Long projectId, @PathVariable Long id, @PathVariable Long tableMappingId) {
        return ResponseEntity.ok(
                successResponse(
                        mappingService.deleteTableMapping(projectId, id, tableMappingId),
                        Message.DELETED, "Table mapping"));
    }

    @GetMapping(ApiConstants.Profile.COLUMN_MAPPINGS)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> listColumnMappings(@PathVariable Long projectId, @PathVariable Long id, @PathVariable Long tableMappingId) {
        return ResponseEntity.ok(
                successResponse(
                        mappingService.listColumnMappings(projectId, id, tableMappingId),
                        Message.SUCCESS, "Column mappings fetched"));
    }

    @PostMapping(ApiConstants.Profile.COLUMN_MAPPINGS)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> saveColumnMappings(@PathVariable Long projectId, @PathVariable Long id, @PathVariable Long tableMappingId, @Valid @RequestBody GlobalApiReq<ColumnMappingsReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        mappingService.saveColumnMappings(projectId, id, tableMappingId, request.getData()),
                        Message.SAVE, "Column mappings"));
    }

    @GetMapping(ApiConstants.Profile.SUGGEST_COLUMN_MAPPINGS)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> suggestColumnMappings(@PathVariable Long projectId, @PathVariable Long id, @PathVariable Long tableMappingId) {
        return ResponseEntity.ok(
                successResponse(
                        mappingService.suggestColumnMappings(projectId, id, tableMappingId),
                        Message.SUCCESS, "Suggestions ready"));
    }

    @GetMapping(ApiConstants.Profile.MEMBERS)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> listMembers(@PathVariable Long projectId, @PathVariable Long id) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.listMembers(projectId, id),
                        Message.SUCCESS, "Profile members fetched"));
    }

    @PostMapping(ApiConstants.Profile.MEMBERS)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> saveMember(@PathVariable Long projectId, @PathVariable Long id, @Valid @RequestBody GlobalApiReq<IDRequest> request) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.saveMember(projectId, id, request.getData().getId()),
                        Message.SAVE, "Profile member"));
    }

    @PostMapping(ApiConstants.Profile.REMOVE_MEMBER)
    @RequiresPermission(module = ModuleCode.MIGRATION_PROFILES, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> removeMember(@PathVariable Long projectId, @PathVariable Long id, @PathVariable Long userId) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.removeMember(projectId, id, userId),
                        Message.SUCCESS, "Profile member removed"));
    }
}
