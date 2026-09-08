package com.migrator.app.service.profile;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.res.DropdownRes;
import com.migrator.app.core.dto.res.PaginatedRes;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceAlreadyExistsException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.handler.PaginatedResHandler;
import com.migrator.app.dto.req.profile.ProfileFilterReq;
import com.migrator.app.dto.req.profile.ProfileReq;
import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.connection.SchemaTableRes;
import com.migrator.app.dto.res.profile.ProfileDetailRes;
import com.migrator.app.dto.res.profile.ProfileRes;
import com.migrator.app.dto.res.profile.SourceJoinRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.environment.Environment;
import com.migrator.app.entity.excel.ExcelSource;
import com.migrator.app.entity.profile.MigrationProfile;
import com.migrator.app.repo.excel.ExcelSourceRepository;
import com.migrator.app.service.migration.source.SourceHandle;
import com.migrator.app.service.migration.source.SourceReaders;
import com.migrator.app.entity.profile.ProfileColumnMapping;
import com.migrator.app.entity.profile.ProfileTableMapping;
import com.migrator.app.entity.profile.ProfileLookupRule;
import com.migrator.app.enums.profile.KeyStrategy;
import com.migrator.app.enums.profile.ProfileStatus;
import com.migrator.app.enums.profile.ResolveVia;
import com.migrator.app.mapper.profile.ProfileMapper;
import com.migrator.app.repo.connection.DbConnectionRepository;
import com.migrator.app.repo.environment.EnvironmentRepository;
import com.migrator.app.repo.profile.MigrationProfileRepository;
import com.migrator.app.repo.profile.ProfileColumnMappingRepository;
import com.migrator.app.repo.profile.ProfileLookupRuleRepository;
import com.migrator.app.repo.profile.ProfileTransformationRepository;
import com.migrator.app.repo.profile.ProfileValidationRuleRepository;
import com.migrator.app.repo.profile.ProfileSourceJoinRepository;
import com.migrator.app.repo.profile.ProfileTableMappingRepository;
import com.migrator.app.repo.project.ProjectRepository;
import com.migrator.app.service.connection.ConnectionService;
import com.migrator.app.service.account.PermissionService;
import com.migrator.app.service.access.ProjectAccess;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Migration profile administration (Project_Requirement.md §5, §24) - the header, its lifecycle,
 * and the schema reads the mapping screens are built from. The mappings themselves live in
 * {@link MappingService}.
 *
 * <p>A profile names two connections, and connections belong to environments the caller may or may
 * not reach - so, exactly as in {@code ConnectionService}, the endpoint guard's view of the project
 * is not enough and every connection named here goes through
 * {@link ConnectionService#requireReachableConnection}. Being able to see a project is not being
 * able to point a migration at its Production database.</p>
 *
 * <p>Schema introspection is re-exposed here rather than the screen calling the connections API,
 * because someone who may build profiles need not hold CONNECTIONS:VIEW - and a mapping screen
 * that cannot list the tables it maps is not a screen. The reads are the same ones, through the
 * same guarded service.</p>
 */
@Service
@RequiredArgsConstructor
public class ProfileService {

    private final MigrationProfileRepository profileRepository;
    private final ProjectAccess projectAccess;
    private final ProfileTableMappingRepository tableMappingRepository;
    private final ProfileColumnMappingRepository columnMappingRepository;
    private final ProfileLookupRuleRepository lookupRuleRepository;
    private final ProfileTransformationRepository transformationRepository;
    private final ProfileValidationRuleRepository validationRuleRepository;
    private final ProfileSourceJoinRepository sourceJoinRepository;
    private final ColumnRuleService columnRuleService;
    private final SourceJoinService sourceJoinService;
    private final ProfileMapper profileMapper;
    private final ProjectRepository projectRepository;
    private final ExcelSourceRepository excelSourceRepository;
    private final SourceReaders readers;
    private final DbConnectionRepository dbConnectionRepository;
    private final EnvironmentRepository environmentRepository;
    private final ConnectionService connectionService;
    private final PermissionService permissionService;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    /**
     * Create or update the profile header. {@code code} is create-only.
     *
     * <p>Changing either connection on an existing profile <b>clears its mappings</b>. A mapping
     * names particular tables and columns; kept against a different database it would describe a
     * schema that may not exist, while still looking configured on screen. Dropping it is loud and
     * recoverable; keeping it is quiet and wrong.</p>
     */
    @Transactional
    public Long saveProfile(Long projectId, ProfileReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");

        // The source is whichever kind the request says, and exactly one of the two references
        // must be set. Enforced here rather than by a check constraint: a constraint spanning two
        // nullable columns would have to be rewritten for every source kind added after this one.
        assertSourceValid(projectId, req);

        // The destination must exist in this project and be reachable by the caller. Disabled is
        // allowed: a profile can be built against a connection that is currently switched off.
        connectionService.requireReachableConnection(projectId, req.getDestinationConnectionId());
        assertNameAvailable(projectId, req.getName(), req.getId());

        MigrationProfile profile;
        boolean connectionsChanged = false;
        if (req.getId() == null) {
            assertCodeAvailable(projectId, req.getCode());
            profile = MigrationProfile.builder()
                    .projectId(projectId)
                    .code(req.getCode())
                    .status(ProfileStatus.DRAFT)
                    .build();
        } else {
            profile = requireProfile(projectId, req.getId());
            // Repointing the source at a different database, a different workbook, or a different
            // kind of source altogether all invalidate the mappings equally.
            connectionsChanged = profile.getSourceKind() != req.getSourceKind()
                    || !java.util.Objects.equals(
                            profile.getSourceConnectionId(), req.getSourceConnectionId())
                    || !java.util.Objects.equals(
                            profile.getExcelSourceId(), req.getExcelSourceId())
                    || !profile.getDestinationConnectionId().equals(req.getDestinationConnectionId());
        }

        profile.setName(req.getName());
        profile.setDescription(req.getDescription());
        profile.setSourceKind(req.getSourceKind());
        // Only one of these is ever set, and the other is cleared rather than left behind: a stale
        // connection id on an Excel profile is a value something will eventually read and believe.
        profile.setSourceConnectionId(
                req.getSourceKind().isDatabase() ? req.getSourceConnectionId() : null);
        profile.setExcelSourceId(
                req.getSourceKind().isDatabase() ? null : req.getExcelSourceId());
        profile.setDestinationConnectionId(req.getDestinationConnectionId());
        if (req.getKeyStrategy() == com.migrator.app.enums.profile.KeyStrategy.DETERMINISTIC_UUID
                || req.getKeyStrategy() == com.migrator.app.enums.profile.KeyStrategy.FROM_SOURCE_COLUMN)
            throw new BadRequestException("This key strategy is not executable yet.");
        profile.setKeyStrategy(req.getKeyStrategy());
        profile.setBatchSize(req.getBatchSize());
        profile.setMaxRetries(req.getMaxRetries());
        profile.setRetryDelaySeconds(req.getRetryDelaySeconds());

        if (connectionsChanged) {
            columnRuleService.deleteForProfile(profile.getId());
            sourceJoinService.deleteForProfile(profile.getId());
            columnMappingRepository.deleteAllByProfile(profile.getId());
            tableMappingRepository.deleteAllByProfile(profile.getId());
            // Nothing is mapped any more, so it cannot be runnable either.
            profile.setStatus(ProfileStatus.DRAFT);
            profile.setVersion(profile.getVersion() + 1);
        }

        return profileRepository.save(profile).getId();
    }

    public PaginatedRes<ProfileRes> listProfiles(Long projectId, ProfileFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");

        Long userId = authenticatedUser.getId();
        return PaginatedResHandler.getPaginatedData(profileMapper.getProfiles(
                projectId,
                req.getStatus() == null ? "" : req.getStatus().name(),
                req.getConnectionId(),
                req.getSearchValue(),
                userId,
                projectAccess.isSystemAdmin(userId),
                req.getPagination()));
    }

    /** The profile with its table mappings - what the wizard loads when it opens. */
    public ProfileDetailRes getProfileDetail(Long projectId, Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationProfile profile = requireProfile(projectId, id);
        List<TableMappingRes> tables = listTableMappings(profile);
        return ProfileDetailRes.builder()
                .profile(toRes(profile, tables))
                .tables(tables)
                .activationBlockers(activationBlockers(profile, tables))
                .build();
    }

    /** Runnable profiles, for the migration launcher in later slices. */
    public List<DropdownRes> listProfileOptions(Long projectId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");
        return profileMapper.getProfileOptions(projectId);
    }

    /**
     * §5 "Duplicate". Copies the header and every mapping beneath it, as a fresh DRAFT at version
     * 1 - the copy has its own history from here, and starting it ACTIVE would mean a profile
     * nobody has looked at could be run.
     */
    @Transactional
    public Long duplicateProfile(Long projectId, Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationProfile source = requireProfile(projectId, id);

        MigrationProfile copy = profileRepository.save(MigrationProfile.builder()
                .projectId(projectId)
                .code(nextAvailableCode(projectId, source.getCode()))
                .name(nextAvailableName(projectId, source.getName()))
                .description(source.getDescription())
                .sourceKind(source.getSourceKind())
                .sourceConnectionId(source.getSourceConnectionId())
                .excelSourceId(source.getExcelSourceId())
                .destinationConnectionId(source.getDestinationConnectionId())
                .status(ProfileStatus.DRAFT)
                .version(1)
                .keyStrategy(source.getKeyStrategy())
                .batchSize(source.getBatchSize())
                .maxRetries(source.getMaxRetries())
                .retryDelaySeconds(source.getRetryDelaySeconds())
                .build());

        // Column mappings hang off table mappings, whose ids are new - so the old-to-new id map is
        // built as the tables are copied and used to re-point the columns.
        Map<Long, Long> tableIdByOriginal = new HashMap<>();
        for (ProfileTableMapping original : tableMappingRepository.findByProfile(source.getId())) {
            ProfileTableMapping copied = tableMappingRepository.save(ProfileTableMapping.builder()
                    .profileId(copy.getId())
                    .sourceSchema(original.getSourceSchema())
                    .sourceTable(original.getSourceTable())
                    .destinationSchema(original.getDestinationSchema())
                    .destinationTable(original.getDestinationTable())
                    .included(original.isIncluded())
                    .executionOrder(original.getExecutionOrder())
                    .writeMode(original.getWriteMode())
                    .keyColumns(original.getKeyColumns())
                    .duplicateAction(original.getDuplicateAction())
                    .resetSequence(original.isResetSequence())
                    .detectDuplicateRows(original.isDetectDuplicateRows())
                    .validateForeignKeys(original.isValidateForeignKeys())
                    .reconcileChecksumColumn(original.getReconcileChecksumColumn())
                    .logicalEntity(original.getLogicalEntity())
                    .sourceBusinessKey(original.getSourceBusinessKey())
                    .keyStrategy(original.getKeyStrategy())
                    .keySourceColumn(original.getKeySourceColumn())
                    .build());
            tableIdByOriginal.put(original.getId(), copied.getId());
        }

        // Saved one at a time rather than in a batch, because each copy's id is needed to
        // re-point the lookup, transformation and validation rules that hang off it.
        Map<Long, Long> columnIdByOriginal = new HashMap<>();
        for (ProfileColumnMapping original : columnMappingRepository.findByProfile(source.getId())) {
            Long newTableId = tableIdByOriginal.get(original.getTableMappingId());
            if (newTableId == null) {
                continue;
            }
            ProfileColumnMapping copied = columnMappingRepository.save(ProfileColumnMapping.builder()
                    .tableMappingId(newTableId)
                    .profileId(copy.getId())
                    .destinationColumn(original.getDestinationColumn())
                    .destinationDataType(original.getDestinationDataType())
                    .sourceColumn(original.getSourceColumn())
                    .sourceDataType(original.getSourceDataType())
                    .mappingType(original.getMappingType())
                    .included(original.isIncluded())
                    .constantValue(original.getConstantValue())
                    .sourceColumns(original.getSourceColumns())
                    .separator(original.getSeparator())
                    .splitIndex(original.getSplitIndex())
                    .expression(original.getExpression())
                    .defaultValue(original.getDefaultValue())
                    .blankAsNull(original.isBlankAsNull())
                    .destinationNullable(original.isDestinationNullable())
                    .destinationPrimaryKey(original.isDestinationPrimaryKey())
                    .ordinalPosition(original.getOrdinalPosition())
                    .resolvePhase(original.getResolvePhase())
                    .build());
            columnIdByOriginal.put(original.getId(), copied.getId());
        }
        columnRuleService.copyForProfile(source.getId(), copy.getId(), columnIdByOriginal);
        sourceJoinService.copyForProfile(source.getId(), copy.getId(), tableIdByOriginal);

        return copy.getId();
    }

    /**
     * §5 "Activate / Deactivate". Activating is refused with a reason when the profile could not
     * actually run - a profile marked ready that migrates nothing is the failure mode this exists
     * to prevent. Deactivating is always allowed; stopping is never the risky direction.
     */
    @Transactional
    public ProfileStatus toggleProfile(Long projectId, Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationProfile profile = requireProfile(projectId, id);

        if (profile.getStatus() == ProfileStatus.ACTIVE) {
            profile.setStatus(ProfileStatus.INACTIVE);
        } else {
            List<String> blockers = activationBlockers(profile, listTableMappings(profile));
            if (!blockers.isEmpty()) {
                throw new BadRequestException(String.join(" ", blockers));
            }
            profile.setStatus(ProfileStatus.ACTIVE);
        }
        profileRepository.save(profile);
        return profile.getStatus();
    }

    @Transactional
    public Boolean deleteProfile(Long projectId, Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        requireProfile(projectId, id);
        // Mappings are hard-deleted rather than soft: they have no meaning without their profile,
        // and leaving them behind would slowly fill the table with rows nothing can reach. The
        // rules go first - they hang off the column mappings about to disappear.
        columnRuleService.deleteForProfile(id);
        sourceJoinService.deleteForProfile(id);
        columnMappingRepository.deleteAllByProfile(id);
        tableMappingRepository.deleteAllByProfile(id);
        profileRepository.deleteById(id);
        return true;
    }

    /** Clears a project's profiles and their mappings; called when the project itself goes. */
    @Transactional
    public void deleteByProject(Long projectId) {
        projectAccess.assertCanAccess(projectId);
        lookupRuleRepository.deleteAllByProject(projectId);
        transformationRepository.deleteAllByProject(projectId);
        validationRuleRepository.deleteAllByProject(projectId);
        sourceJoinRepository.deleteAllByProject(projectId);
        columnMappingRepository.deleteAllByProject(projectId);
        tableMappingRepository.deleteAllByProject(projectId);
        profileRepository.deleteAllByProject(projectId);
    }

    // --- schema reads, for the mapping screens ---------------------------------------------

    /**
     * The datasets the profile's source offers - tables, or the sheets of a workbook.
     *
     * <p>Routed through the reader rather than straight to the connection service, so the mapping
     * editor lists sheets for an Excel profile without knowing that is what it is doing. Row counts
     * are what the reader can say: exact for a sheet, the planner's estimate for a table.</p>
     */
    public List<SchemaTableRes> listSourceTables(Long projectId, Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationProfile profile = requireProfile(projectId, id);
        if (profile.getSourceKind().isDatabase()) {
            return connectionService.listTables(projectId, profile.getSourceConnectionId());
        }
        SourceHandle source = sourceOf(profile);
        return readers.forSource(source).listDatasets(source).stream()
                .map(name -> SchemaTableRes.builder()
                        .tableName(name)
                        .estimatedRows(readers.forSource(source).estimateRows(source,
                                com.migrator.app.dto.res.profile.TableMappingRes.builder()
                                        .sourceTable(name).build()))
                        .build())
                .toList();
    }

    public List<SchemaTableRes> listDestinationTables(Long projectId, Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        return connectionService.listTables(
                projectId, requireProfile(projectId, id).getDestinationConnectionId());
    }

    public List<SchemaColumnRes> listSourceColumns(Long projectId, Long id, String tableName) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationProfile profile = requireProfile(projectId, id);
        if (profile.getSourceKind().isDatabase()) {
            return connectionService.listColumns(projectId, profile.getSourceConnectionId(), tableName);
        }
        SourceHandle source = sourceOf(profile);
        return readers.forSource(source).describe(source, tableName);
    }

    /**
     * The profile's source as a handle a reader can use.
     *
     * <p>Public because preflight and the engine need the same resolution, and two places computing
     * it independently is how they end up disagreeing about which workbook a profile reads.</p>
     */
    public SourceHandle sourceOf(MigrationProfile profile) {
        if (profile.getSourceKind().isDatabase()) {
            return SourceHandle.ofDatabase(EntityLookupUtil.findByIdOrThrow(
                    dbConnectionRepository, profile.getSourceConnectionId(), "Source connection"));
        }
        return SourceHandle.ofExcel(EntityLookupUtil.findByIdOrThrow(
                excelSourceRepository, profile.getExcelSourceId(), "Uploaded workbook"));
    }

    /**
     * Exactly one source, of the kind the request names.
     *
     * <p>A request that sets neither, or sets both, is refused rather than quietly resolved by
     * precedence. "Whichever one is set wins" is the rule that silently keeps a stale connection id
     * on a profile somebody switched to Excel.</p>
     */
    private void assertSourceValid(Long projectId, ProfileReq req) {
        if (req.getSourceKind() == null) {
            throw new BadRequestException("Say what this profile reads from.");
        }
        if (req.getSourceKind().isDatabase()) {
            if (req.getSourceConnectionId() == null) {
                throw new BadRequestException("A database profile needs a source connection.");
            }
            connectionService.requireReachableConnection(projectId, req.getSourceConnectionId());
            return;
        }
        if (req.getExcelSourceId() == null) {
            throw new BadRequestException("An Excel profile needs an uploaded workbook.");
        }
        ExcelSource workbook = EntityLookupUtil.findByIdOrThrow(
                excelSourceRepository, req.getExcelSourceId(), "Uploaded workbook");
        if (!workbook.getProjectId().equals(projectId)) {
            throw new ResourceNotFoundException("Uploaded workbook not found.");
        }
        if (workbook.getParseError() != null) {
            throw new BadRequestException(workbook.getFileName() + " could not be read: "
                    + workbook.getParseError());
        }
    }

    public List<SchemaColumnRes> listDestinationColumns(Long projectId, Long id, String tableName) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        return connectionService.listColumns(
                projectId, requireProfile(projectId, id).getDestinationConnectionId(), tableName);
    }

    // --- shared helpers, used by MappingService too -----------------------------------------

    /**
     * Loads a profile, refusing one from another project and one whose connections the caller
     * cannot reach. All three fail the same way a missing row does - whether it exists somewhere
     * the caller cannot see is not their business.
     */
    public MigrationProfile requireProfile(Long projectId, Long id) {
        projectAccess.assertCanAccess(projectId);
        MigrationProfile profile = loadProfile(projectId, id);
        // An Excel-sourced profile has no source connection to be reachable; its workbook is scoped
        // to the project, which loadProfile has already checked the caller against.
        if (profile.getSourceKind().isDatabase()) {
            assertConnectionReachable(projectId, profile.getSourceConnectionId());
        }
        assertConnectionReachable(projectId, profile.getDestinationConnectionId());
        return profile;
    }

    /**
     * The same load <b>without</b> the caller-reachability check, for the migration engine.
     *
     * <p>Not a loosening of the rule - a relocation of it. The reachability check asks "may the
     * person making this request point a migration at these connections", and it is answered when a
     * run is <em>started</em>, on the request thread, by {@link #requireProfile}. The engine picks
     * the run up later on a background thread where there is no request and no current user, so
     * asking again there cannot mean anything: {@code AuthenticatedUser} is request-scoped, and
     * dereferencing it off a request thread throws rather than denying.</p>
     *
     * <p>Only the engine may call this, and only for a run whose start was already authorised.</p>
     */
    public MigrationProfile loadProfile(Long projectId, Long id) {
        // This low-level loader is also used by the asynchronous migration executor. It must not
        // touch request-scoped authentication; callers handling HTTP requests use requireProfile()
        // first, while the executor has already stored and verified access on the run.
        MigrationProfile profile = EntityLookupUtil.findByIdOrThrow(profileRepository, id, "Migration profile");
        if (!profile.getProjectId().equals(projectId)) {
            throw new ResourceNotFoundException("Migration profile not found.");
        }
        return profile;
    }

    /** Records a structural change, so a run logged later can name the shape of profile it used. */
    @Transactional
    public void bumpVersion(MigrationProfile profile) {
        profile.setVersion(profile.getVersion() + 1);
        profileRepository.save(profile);
    }

    /**
     * Table mappings with their column counts and joined sources, in three queries rather than
     * three per row.
     *
     * <p>Takes the profile rather than its id because the key strategy is a fallback: a mapping
     * that has not chosen one does whatever the profile says, and resolving that here means the
     * screen and the engine read one answer instead of each re-deriving it.</p>
     */
    public List<TableMappingRes> listTableMappings(MigrationProfile profile) {
        Long profileId = profile.getId();
        Map<Long, long[]> counts = new HashMap<>();
        for (Object[] row : columnMappingRepository.countByProfileGroupedByTableMapping(profileId)) {
            counts.put(((Number) row[0]).longValue(),
                    new long[]{((Number) row[1]).longValue(), ((Number) row[2]).longValue()});
        }
        Map<Long, List<SourceJoinRes>> joins = sourceJoinService.loadForProfile(profileId);

        List<TableMappingRes> result = new ArrayList<>();
        for (ProfileTableMapping mapping : tableMappingRepository.findByProfile(profileId)) {
            long[] count = counts.getOrDefault(mapping.getId(), new long[]{0L, 0L});
            result.add(TableMappingRes.builder()
                    .id(mapping.getId())
                    .profileId(mapping.getProfileId())
                    .sourceSchema(mapping.getSourceSchema())
                    .sourceTable(mapping.getSourceTable())
                    .destinationSchema(mapping.getDestinationSchema())
                    .destinationTable(mapping.getDestinationTable())
                    .included(mapping.isIncluded())
                    .executionOrder(mapping.getExecutionOrder())
                    .columnCount(count[0])
                    .includedColumnCount(count[1])
                    .writeMode(mapping.getWriteMode())
                    .keyColumns(mapping.getKeyColumns())
                    .duplicateAction(mapping.getDuplicateAction())
                    .resetSequence(mapping.isResetSequence())
                    .detectDuplicateRows(mapping.isDetectDuplicateRows())
                    .validateForeignKeys(mapping.isValidateForeignKeys())
                    .reconcileChecksumColumn(mapping.getReconcileChecksumColumn())
                    .logicalEntity(mapping.getLogicalEntity())
                    .sourceBusinessKey(mapping.getSourceBusinessKey())
                    .keyStrategy(mapping.getKeyStrategy())
                    .effectiveKeyStrategy(mapping.getKeyStrategy() == null
                            ? profile.getKeyStrategy() : mapping.getKeyStrategy())
                    .keySourceColumn(mapping.getKeySourceColumn())
                    .sourceJoins(joins.getOrDefault(mapping.getId(), List.of()))
                    .build());
        }
        return result;
    }

    // --- internals ---------------------------------------------------------------------------

    /**
     * What stands between this profile and being runnable, in the words the wizard shows. Computed
     * from the mappings on every read rather than stored, because a stored flag would go stale the
     * moment a column mapping changed and would then be a lie about whether a migration can run.
     */
    private List<String> activationBlockers(MigrationProfile profile, List<TableMappingRes> tables) {
        List<String> blockers = new ArrayList<>();

        List<TableMappingRes> included = tables.stream().filter(TableMappingRes::isIncluded).toList();
        if (included.isEmpty()) {
            blockers.add("Map at least one table and include it in the migration.");
        } else {
            List<String> unmapped = included.stream()
                    .filter(table -> table.getIncludedColumnCount() == 0)
                    .map(TableMappingRes::getSourceTable)
                    .toList();
            if (!unmapped.isEmpty()) {
                blockers.add("These tables are included but have no columns mapped: "
                        + String.join(", ", unmapped) + ".");
            }
        }

        blockers.addAll(identityBlockers(profile, included));

        // A profile pointing at a connection that has since been deleted cannot run, and saying so
        // here is far better than the run failing on connect.
        if (profile.getSourceKind().isDatabase()) {
            if (EntityLookupUtil.findByIdOrNull(
                    dbConnectionRepository, profile.getSourceConnectionId()) == null) {
                blockers.add("The source connection no longer exists.");
            }
        } else if (EntityLookupUtil.findByIdOrNull(
                excelSourceRepository, profile.getExcelSourceId()) == null) {
            blockers.add("The uploaded workbook this profile reads from no longer exists.");
        }
        if (EntityLookupUtil.findByIdOrNull(dbConnectionRepository, profile.getDestinationConnectionId()) == null) {
            blockers.add("The destination connection no longer exists.");
        }
        return blockers;
    }

    /**
     * What the cross-table identity configuration still owes (docs/RELATIONSHIPS.md §2, §3).
     *
     * <p>These are reported here rather than refused on save because every one of them is a
     * legitimate half-finished state. Excluding a table mapping while its entity is still
     * referenced, or referencing an entity before the mapping that produces it has been included,
     * is how someone works through a profile a table at a time. What must not happen is running
     * it: a reference resolving to nothing does not fail once, it fails on every row.</p>
     */
    private List<String> identityBlockers(MigrationProfile profile, List<TableMappingRes> included) {
        List<ProfileLookupRule> rules = lookupRuleRepository.findByProfile(profile.getId()).stream()
                .filter(rule -> rule.getResolveVia() == ResolveVia.IDENTITY_MAP)
                .toList();
        if (rules.isEmpty()) {
            return List.of();
        }

        // Only the included mappings can produce anything - an excluded one writes no rows, so it
        // records no keys, so a reference to its entity has nothing to resolve against.
        Set<String> produced = new HashSet<>();
        for (TableMappingRes table : included) {
            if (table.getLogicalEntity() != null) {
                produced.add(table.getLogicalEntity().trim().toLowerCase());
            }
        }

        Set<String> unresolvable = new LinkedHashSet<>();
        for (ProfileLookupRule rule : rules) {
            String entity = rule.getSourceEntity();
            if (entity == null || !produced.contains(entity.trim().toLowerCase())) {
                unresolvable.add(entity == null ? "an unnamed entity" : entity.trim());
            }
        }
        if (unresolvable.isEmpty()) {
            return List.of();
        }
        return List.of("Columns resolve against " + String.join(", ", unresolvable)
                + ", which no included table mapping produces. Include the mapping that writes it, "
                + "or point those columns somewhere else.");
    }

    /**
     * A profile whose connection was deleted is still readable - the caller has to be able to see
     * what broke and repoint it. Only an existing connection is checked for reach.
     */
    private void assertConnectionReachable(Long projectId, Long connectionId) {
        if (EntityLookupUtil.findByIdOrNull(dbConnectionRepository, connectionId) == null) {
            return;
        }
        connectionService.requireReachableConnection(projectId, connectionId);
    }

    private ProfileRes toRes(MigrationProfile profile, List<TableMappingRes> tables) {
        DbConnection source = EntityLookupUtil.findByIdOrNull(
                dbConnectionRepository, profile.getSourceConnectionId());
        DbConnection destination = EntityLookupUtil.findByIdOrNull(
                dbConnectionRepository, profile.getDestinationConnectionId());

        return ProfileRes.builder()
                .id(profile.getId())
                .projectId(profile.getProjectId())
                .code(profile.getCode())
                .name(profile.getName())
                .description(profile.getDescription())
                .sourceKind(profile.getSourceKind())
                .sourceConnectionId(profile.getSourceConnectionId())
                .excelSourceId(profile.getExcelSourceId())
                .sourceConnectionName(source == null ? null : source.getName())
                .sourceEnvironmentName(environmentNameOf(source))
                .destinationConnectionId(profile.getDestinationConnectionId())
                .destinationConnectionName(destination == null ? null : destination.getName())
                .destinationEnvironmentName(environmentNameOf(destination))
                .destinationProduction(isProduction(destination))
                .status(profile.getStatus())
                .version(profile.getVersion())
                .keyStrategy(profile.getKeyStrategy())
                .batchSize(profile.getBatchSize())
                .maxRetries(profile.getMaxRetries())
                .retryDelaySeconds(profile.getRetryDelaySeconds())
                .tableCount(tables.size())
                .includedTableCount(tables.stream().filter(TableMappingRes::isIncluded).count())
                .build();
    }

    /** Whether this connection's environment is marked production (§23). */
    private boolean isProduction(DbConnection connection) {
        if (connection == null) {
            return false;
        }
        Environment environment = EntityLookupUtil.findByIdOrNull(
                environmentRepository, connection.getEnvironmentId());
        return environment != null && environment.isProduction();
    }

    private String environmentNameOf(DbConnection connection) {
        if (connection == null) {
            return null;
        }
        Environment environment = EntityLookupUtil.findByIdOrNull(
                environmentRepository, connection.getEnvironmentId());
        return environment == null ? null : environment.getName();
    }

    /** Checks soft-deleted rows too - the unique constraint covers them. */
    private void assertCodeAvailable(Long projectId, String code) {
        profileRepository.findByProjectAndCode(projectId, code).ifPresent(existing -> {
            throw new ResourceAlreadyExistsException("A profile with this code already exists in the project.");
        });
    }

    private void assertNameAvailable(Long projectId, String name, Long currentId) {
        profileRepository.findActiveByProjectAndName(projectId, name).ifPresent(existing -> {
            if (!existing.getId().equals(currentId)) {
                throw new ResourceAlreadyExistsException("A profile with this name already exists in the project.");
            }
        });
    }

    /**
     * {@code ORDERS_COPY}, then {@code ORDERS_COPY_2}, and so on. Duplicating is a one-click
     * action, so it has to produce a valid profile rather than a unique-constraint error the
     * second time someone uses it.
     */
    private String nextAvailableCode(Long projectId, String code) {
        String base = trimTo(code + "_COPY", 60);
        if (profileRepository.findByProjectAndCode(projectId, base).isEmpty()) {
            return base;
        }
        for (int suffix = 2; suffix < 1000; suffix++) {
            String candidate = trimTo(code + "_COPY_" + suffix, 60);
            if (profileRepository.findByProjectAndCode(projectId, candidate).isEmpty()) {
                return candidate;
            }
        }
        throw new BadRequestException("Too many copies of this profile already exist.");
    }

    private String nextAvailableName(Long projectId, String name) {
        String base = trimTo(name + " (copy)", 100);
        if (profileRepository.findActiveByProjectAndName(projectId, base).isEmpty()) {
            return base;
        }
        for (int suffix = 2; suffix < 1000; suffix++) {
            String candidate = trimTo(name + " (copy " + suffix + ")", 100);
            if (profileRepository.findActiveByProjectAndName(projectId, candidate).isEmpty()) {
                return candidate;
            }
        }
        throw new BadRequestException("Too many copies of this profile already exist.");
    }

    /** Keeps the generated code or name inside its column, cutting the original rather than the suffix. */
    private String trimTo(String value, int max) {
        return value.length() <= max ? value : value.substring(value.length() - max);
    }
}
