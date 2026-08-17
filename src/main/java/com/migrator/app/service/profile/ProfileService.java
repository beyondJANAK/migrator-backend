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
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.environment.Environment;
import com.migrator.app.entity.profile.MigrationProfile;
import com.migrator.app.entity.profile.ProfileColumnMapping;
import com.migrator.app.entity.profile.ProfileTableMapping;
import com.migrator.app.enums.profile.ProfileStatus;
import com.migrator.app.mapper.profile.ProfileMapper;
import com.migrator.app.repo.connection.DbConnectionRepository;
import com.migrator.app.repo.environment.EnvironmentRepository;
import com.migrator.app.repo.profile.MigrationProfileRepository;
import com.migrator.app.repo.profile.ProfileColumnMappingRepository;
import com.migrator.app.repo.profile.ProfileLookupRuleRepository;
import com.migrator.app.repo.profile.ProfileTransformationRepository;
import com.migrator.app.repo.profile.ProfileValidationRuleRepository;
import com.migrator.app.repo.profile.ProfileTableMappingRepository;
import com.migrator.app.repo.project.ProjectRepository;
import com.migrator.app.service.connection.ConnectionService;
import com.migrator.app.service.account.PermissionService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
    private final ProfileTableMappingRepository tableMappingRepository;
    private final ProfileColumnMappingRepository columnMappingRepository;
    private final ProfileLookupRuleRepository lookupRuleRepository;
    private final ProfileTransformationRepository transformationRepository;
    private final ProfileValidationRuleRepository validationRuleRepository;
    private final ColumnRuleService columnRuleService;
    private final ProfileMapper profileMapper;
    private final ProjectRepository projectRepository;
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
    public Long saveProfile(Long projectId, ProfileReq req, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");

        // Both must exist in this project and be reachable by the caller. Disabled is allowed:
        // a profile can be built against a connection that is currently switched off.
        connectionService.requireReachableConnection(projectId, req.getSourceConnectionId());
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
            connectionsChanged = !profile.getSourceConnectionId().equals(req.getSourceConnectionId())
                    || !profile.getDestinationConnectionId().equals(req.getDestinationConnectionId());
        }

        profile.setName(req.getName());
        profile.setDescription(req.getDescription());
        profile.setSourceConnectionId(req.getSourceConnectionId());
        profile.setDestinationConnectionId(req.getDestinationConnectionId());
        profile.setBatchSize(req.getBatchSize());
        profile.setMaxRetries(req.getMaxRetries());
        profile.setRetryDelaySeconds(req.getRetryDelaySeconds());

        if (connectionsChanged) {
            columnRuleService.deleteForProfile(profile.getId());
            columnMappingRepository.deleteAllByProfile(profile.getId());
            tableMappingRepository.deleteAllByProfile(profile.getId());
            // Nothing is mapped any more, so it cannot be runnable either.
            profile.setStatus(ProfileStatus.DRAFT);
            profile.setVersion(profile.getVersion() + 1);
        }

        return profileRepository.save(profile).getId();
    }

    public PaginatedRes<ProfileRes> listProfiles(Long projectId, ProfileFilterReq req, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");

        Long userId = authenticatedUser.getId();
        return PaginatedResHandler.getPaginatedData(profileMapper.getProfiles(
                projectId,
                req.getStatus() == null ? "" : req.getStatus().name(),
                req.getConnectionId(),
                req.getSearchValue(),
                userId,
                permissionService.administersProjects(userId),
                req.getPagination()));
    }

    /** The profile with its table mappings - what the wizard loads when it opens. */
    public ProfileDetailRes getProfileDetail(Long projectId, Long id, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        MigrationProfile profile = requireProfile(projectId, id);
        List<TableMappingRes> tables = listTableMappings(profile.getId());
        return ProfileDetailRes.builder()
                .profile(toRes(profile, tables))
                .tables(tables)
                .activationBlockers(activationBlockers(profile, tables))
                .build();
    }

    /** Runnable profiles, for the migration launcher in later slices. */
    public List<DropdownRes> listProfileOptions(Long projectId, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");
        return profileMapper.getProfileOptions(projectId);
    }

    /**
     * §5 "Duplicate". Copies the header and every mapping beneath it, as a fresh DRAFT at version
     * 1 - the copy has its own history from here, and starting it ACTIVE would mean a profile
     * nobody has looked at could be run.
     */
    @Transactional
    public Long duplicateProfile(Long projectId, Long id, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        MigrationProfile source = requireProfile(projectId, id);

        MigrationProfile copy = profileRepository.save(MigrationProfile.builder()
                .projectId(projectId)
                .code(nextAvailableCode(projectId, source.getCode()))
                .name(nextAvailableName(projectId, source.getName()))
                .description(source.getDescription())
                .sourceConnectionId(source.getSourceConnectionId())
                .destinationConnectionId(source.getDestinationConnectionId())
                .status(ProfileStatus.DRAFT)
                .version(1)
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
                    .build());
            columnIdByOriginal.put(original.getId(), copied.getId());
        }
        columnRuleService.copyForProfile(source.getId(), copy.getId(), columnIdByOriginal);

        return copy.getId();
    }

    /**
     * §5 "Activate / Deactivate". Activating is refused with a reason when the profile could not
     * actually run - a profile marked ready that migrates nothing is the failure mode this exists
     * to prevent. Deactivating is always allowed; stopping is never the risky direction.
     */
    @Transactional
    public ProfileStatus toggleProfile(Long projectId, Long id, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        MigrationProfile profile = requireProfile(projectId, id);

        if (profile.getStatus() == ProfileStatus.ACTIVE) {
            profile.setStatus(ProfileStatus.INACTIVE);
        } else {
            List<String> blockers = activationBlockers(profile, listTableMappings(profile.getId()));
            if (!blockers.isEmpty()) {
                throw new BadRequestException(String.join(" ", blockers));
            }
            profile.setStatus(ProfileStatus.ACTIVE);
        }
        profileRepository.save(profile);
        return profile.getStatus();
    }

    @Transactional
    public Boolean deleteProfile(Long projectId, Long id, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        requireProfile(projectId, id);
        // Mappings are hard-deleted rather than soft: they have no meaning without their profile,
        // and leaving them behind would slowly fill the table with rows nothing can reach. The
        // rules go first - they hang off the column mappings about to disappear.
        columnRuleService.deleteForProfile(id);
        columnMappingRepository.deleteAllByProfile(id);
        tableMappingRepository.deleteAllByProfile(id);
        profileRepository.deleteById(id);
        return true;
    }

    /** Clears a project's profiles and their mappings; called when the project itself goes. */
    @Transactional
    public void deleteByProject(Long projectId) {
        lookupRuleRepository.deleteAllByProject(projectId);
        transformationRepository.deleteAllByProject(projectId);
        validationRuleRepository.deleteAllByProject(projectId);
        columnMappingRepository.deleteAllByProject(projectId);
        tableMappingRepository.deleteAllByProject(projectId);
        profileRepository.deleteAllByProject(projectId);
    }

    // --- schema reads, for the mapping screens ---------------------------------------------

    public List<SchemaTableRes> listSourceTables(Long projectId, Long id, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return connectionService.listTables(projectId, requireProfile(projectId, id).getSourceConnectionId(), urn);
    }

    public List<SchemaTableRes> listDestinationTables(Long projectId, Long id, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return connectionService.listTables(
                projectId, requireProfile(projectId, id).getDestinationConnectionId(), urn);
    }

    public List<SchemaColumnRes> listSourceColumns(Long projectId, Long id, String tableName, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return connectionService.listColumns(
                projectId, requireProfile(projectId, id).getSourceConnectionId(), tableName, urn);
    }

    public List<SchemaColumnRes> listDestinationColumns(Long projectId, Long id, String tableName, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return connectionService.listColumns(
                projectId, requireProfile(projectId, id).getDestinationConnectionId(), tableName, urn);
    }

    // --- shared helpers, used by MappingService too -----------------------------------------

    /**
     * Loads a profile, refusing one from another project and one whose connections the caller
     * cannot reach. All three fail the same way a missing row does - whether it exists somewhere
     * the caller cannot see is not their business.
     */
    public MigrationProfile requireProfile(Long projectId, Long id) {
        MigrationProfile profile = EntityLookupUtil.findByIdOrThrow(profileRepository, id, "Migration profile");
        if (!profile.getProjectId().equals(projectId)) {
            throw new ResourceNotFoundException("Migration profile not found.");
        }
        assertConnectionReachable(projectId, profile.getSourceConnectionId());
        assertConnectionReachable(projectId, profile.getDestinationConnectionId());
        return profile;
    }

    /** Records a structural change, so a run logged later can name the shape of profile it used. */
    @Transactional
    public void bumpVersion(MigrationProfile profile) {
        profile.setVersion(profile.getVersion() + 1);
        profileRepository.save(profile);
    }

    /** Table mappings with their column counts, in one pass rather than a query per row. */
    public List<TableMappingRes> listTableMappings(Long profileId) {
        Map<Long, long[]> counts = new HashMap<>();
        for (Object[] row : columnMappingRepository.countByProfileGroupedByTableMapping(profileId)) {
            counts.put(((Number) row[0]).longValue(),
                    new long[]{((Number) row[1]).longValue(), ((Number) row[2]).longValue()});
        }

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

        // A profile pointing at a connection that has since been deleted cannot run, and saying so
        // here is far better than the run failing on connect.
        if (EntityLookupUtil.findByIdOrNull(dbConnectionRepository, profile.getSourceConnectionId()) == null) {
            blockers.add("The source connection no longer exists.");
        }
        if (EntityLookupUtil.findByIdOrNull(dbConnectionRepository, profile.getDestinationConnectionId()) == null) {
            blockers.add("The destination connection no longer exists.");
        }
        return blockers;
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
                .sourceConnectionId(profile.getSourceConnectionId())
                .sourceConnectionName(source == null ? null : source.getName())
                .sourceEnvironmentName(environmentNameOf(source))
                .destinationConnectionId(profile.getDestinationConnectionId())
                .destinationConnectionName(destination == null ? null : destination.getName())
                .destinationEnvironmentName(environmentNameOf(destination))
                .status(profile.getStatus())
                .version(profile.getVersion())
                .batchSize(profile.getBatchSize())
                .maxRetries(profile.getMaxRetries())
                .retryDelaySeconds(profile.getRetryDelaySeconds())
                .tableCount(tables.size())
                .includedTableCount(tables.stream().filter(TableMappingRes::isIncluded).count())
                .build();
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
