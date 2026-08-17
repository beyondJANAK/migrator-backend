package com.migrator.app.controller.profile;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.dto.req.profile.ColumnMappingsReq;
import com.migrator.app.dto.req.profile.ProfileFilterReq;
import com.migrator.app.dto.req.profile.ProfileReq;
import com.migrator.app.dto.req.profile.TableMappingsReq;
import com.migrator.app.service.profile.MappingService;
import com.migrator.app.service.profile.ProfileService;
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
 * Migration profile administration and its table/column mappings (Project_Requirement.md §5, §8,
 * §9). Gated on the MIGRATION_PROFILES module within the project in the path; the service narrows
 * further to the environments the caller's membership reaches, which the annotation cannot see.
 *
 * <p>Saving mappings is an UPDATE on the profile, not a CREATE, whatever it does to individual
 * mapping rows: the thing being changed is the profile, and someone allowed to create profiles but
 * not to edit them must not be able to rewrite an existing one's mappings.</p>
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Profile.PROFILES_URL)
public class ProfileController extends BaseController {

    private final ProfileService profileService;
    private final MappingService mappingService;

    @PostMapping
    @PreAuthorize("(#request.data.id == null and hasPermission(#projectId, 'MIGRATION_PROFILES', 'CREATE'))"
            + " or (#request.data.id != null and hasPermission(#projectId, 'MIGRATION_PROFILES', 'UPDATE'))")
    public ResponseEntity<GlobalApiRes<?>> saveProfile(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<ProfileReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.saveProfile(projectId, request.getData(), urn),
                        Message.SAVE, "Migration profile"));
    }

    @PostMapping(GlobalApiConstants.Generic.PAGE)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> listProfiles(@PathVariable Long projectId, @Valid @RequestBody GlobalApiReq<ProfileFilterReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.listProfiles(projectId, request.getData(), urn),
                        Message.SUCCESS, "Migration profiles fetched"));
    }

    @GetMapping(GlobalApiConstants.Generic.FETCH_BY_ID)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> getProfile(@PathVariable Long projectId, @PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.getProfileDetail(projectId, id, urn),
                        Message.SUCCESS, "Migration profile fetched"));
    }

    /** Runnable profiles only, for the migration launcher in later slices. */
    @GetMapping(GlobalApiConstants.Generic.DROPDOWN)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> profileOptions(@PathVariable Long projectId, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.listProfileOptions(projectId, urn),
                        Message.SUCCESS, "Migration profiles fetched"));
    }

    /** §5 "Duplicate" - a new profile, so CREATE rather than UPDATE. */
    @PostMapping(ApiConstants.Profile.DUPLICATE)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'CREATE')")
    public ResponseEntity<GlobalApiRes<?>> duplicateProfile(@PathVariable Long projectId, @PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.duplicateProfile(projectId, id, urn),
                        Message.SAVE, "Migration profile"));
    }

    /** §5 "Activate / Deactivate". Refused with a reason when the profile could not actually run. */
    @PostMapping(GlobalApiConstants.Generic.TOGGLE)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'UPDATE')")
    public ResponseEntity<GlobalApiRes<?>> toggleProfile(@PathVariable Long projectId, @PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.toggleProfile(projectId, id, urn),
                        Message.UPDATE, "Migration profile status"));
    }

    @PostMapping(GlobalApiConstants.Generic.DELETE)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'DELETE')")
    public ResponseEntity<GlobalApiRes<?>> deleteProfile(@PathVariable Long projectId, @PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.deleteProfile(projectId, id, urn),
                        Message.DELETED, "Migration profile"));
    }

    // --- schema, for the mapping screens ------------------------------------------------------

    @GetMapping(ApiConstants.Profile.SOURCE_TABLES)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> sourceTables(@PathVariable Long projectId, @PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.listSourceTables(projectId, id, urn),
                        Message.SUCCESS, "Tables fetched"));
    }

    @GetMapping(ApiConstants.Profile.DESTINATION_TABLES)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> destinationTables(@PathVariable Long projectId, @PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.listDestinationTables(projectId, id, urn),
                        Message.SUCCESS, "Tables fetched"));
    }

    @GetMapping(ApiConstants.Profile.SOURCE_COLUMNS)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> sourceColumns(@PathVariable Long projectId, @PathVariable Long id, @RequestParam String tableName, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.listSourceColumns(projectId, id, tableName, urn),
                        Message.SUCCESS, "Columns fetched"));
    }

    @GetMapping(ApiConstants.Profile.DESTINATION_COLUMNS)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> destinationColumns(@PathVariable Long projectId, @PathVariable Long id, @RequestParam String tableName, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        profileService.listDestinationColumns(projectId, id, tableName, urn),
                        Message.SUCCESS, "Columns fetched"));
    }

    // --- table mappings (§8) -------------------------------------------------------------------

    @GetMapping(ApiConstants.Profile.TABLE_MAPPINGS)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> listTableMappings(@PathVariable Long projectId, @PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        mappingService.listTableMappings(projectId, id, urn),
                        Message.SUCCESS, "Table mappings fetched"));
    }

    @PostMapping(ApiConstants.Profile.TABLE_MAPPINGS)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'UPDATE')")
    public ResponseEntity<GlobalApiRes<?>> saveTableMappings(@PathVariable Long projectId, @PathVariable Long id, @Valid @RequestBody GlobalApiReq<TableMappingsReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        mappingService.saveTableMappings(projectId, id, request.getData(), urn),
                        Message.SAVE, "Table mappings"));
    }

    /**
     * §8 "Auto Mapping". A proposal only - nothing is written until the client posts it back
     * through {@link #saveTableMappings}.
     */
    @GetMapping(ApiConstants.Profile.SUGGEST_TABLE_MAPPINGS)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'UPDATE')")
    public ResponseEntity<GlobalApiRes<?>> suggestTableMappings(@PathVariable Long projectId, @PathVariable Long id, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        mappingService.suggestTableMappings(projectId, id, urn),
                        Message.SUCCESS, "Suggestions ready"));
    }

    @PostMapping(ApiConstants.Profile.DELETE_TABLE_MAPPING)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'UPDATE')")
    public ResponseEntity<GlobalApiRes<?>> deleteTableMapping(@PathVariable Long projectId, @PathVariable Long id, @PathVariable Long tableMappingId, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        mappingService.deleteTableMapping(projectId, id, tableMappingId, urn),
                        Message.DELETED, "Table mapping"));
    }

    // --- column mappings (§9) ------------------------------------------------------------------

    @GetMapping(ApiConstants.Profile.COLUMN_MAPPINGS)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'VIEW')")
    public ResponseEntity<GlobalApiRes<?>> listColumnMappings(@PathVariable Long projectId, @PathVariable Long id, @PathVariable Long tableMappingId, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        mappingService.listColumnMappings(projectId, id, tableMappingId, urn),
                        Message.SUCCESS, "Column mappings fetched"));
    }

    @PostMapping(ApiConstants.Profile.COLUMN_MAPPINGS)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'UPDATE')")
    public ResponseEntity<GlobalApiRes<?>> saveColumnMappings(@PathVariable Long projectId, @PathVariable Long id, @PathVariable Long tableMappingId, @Valid @RequestBody GlobalApiReq<ColumnMappingsReq> request, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        mappingService.saveColumnMappings(projectId, id, tableMappingId, request.getData(), urn),
                        Message.SAVE, "Column mappings"));
    }

    /** §9 "Auto Mapping" - a proposal for every destination column, matched or not. */
    @GetMapping(ApiConstants.Profile.SUGGEST_COLUMN_MAPPINGS)
    @PreAuthorize("hasPermission(#projectId, 'MIGRATION_PROFILES', 'UPDATE')")
    public ResponseEntity<GlobalApiRes<?>> suggestColumnMappings(@PathVariable Long projectId, @PathVariable Long id, @PathVariable Long tableMappingId, @RequestHeader(name = GlobalAppConstants.HEADER_NAME_URN, required = false) String urn) {
        return ResponseEntity.ok(
                successResponse(
                        mappingService.suggestColumnMappings(projectId, id, tableMappingId, urn),
                        Message.SUCCESS, "Suggestions ready"));
    }
}
