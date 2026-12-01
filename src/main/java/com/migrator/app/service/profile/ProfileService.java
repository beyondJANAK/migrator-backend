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
import com.migrator.app.core.utils.common.NullAwareBeanUtils;
import com.migrator.app.core.utils.handler.PaginatedResHandler;
import com.migrator.app.dto.req.profile.ProfileFilterReq;
import com.migrator.app.dto.req.profile.ProfileReq;
import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.connection.SchemaTableRes;
import com.migrator.app.dto.res.profile.ProfileRes;
import com.migrator.app.dto.res.profile.SourceJoinRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.entity.excel.ExcelSource;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.profile.MigrationProfile;
import com.migrator.app.entity.profile.ProfileMember;
import com.migrator.app.entity.profile.ProfileColumnMapping;
import com.migrator.app.entity.profile.ProfileLookupRule;
import com.migrator.app.entity.profile.ProfileTableMapping;
import com.migrator.app.enums.profile.KeyStrategy;
import com.migrator.app.enums.profile.ProfileStatus;
import com.migrator.app.enums.profile.ResolveVia;
import com.migrator.app.enums.profile.SourceKind;
import com.migrator.app.mapper.profile.ProfileMapper;
import com.migrator.app.repo.connection.DbConnectionRepository;
import com.migrator.app.repo.excel.ExcelSourceRepository;
import com.migrator.app.repo.profile.MigrationProfileRepository;
import com.migrator.app.repo.profile.ProfileColumnMappingRepository;
import com.migrator.app.repo.profile.ProfileLookupRuleRepository;
import com.migrator.app.repo.profile.ProfileSourceJoinRepository;
import com.migrator.app.repo.profile.ProfileTableMappingRepository;
import com.migrator.app.repo.profile.ProfileTransformationRepository;
import com.migrator.app.repo.profile.ProfileValidationRuleRepository;
import com.migrator.app.repo.project.ProjectRepository;
import com.migrator.app.repo.account.UserRepository;
import com.migrator.app.repo.profile.ProfileMemberRepository;
import com.migrator.app.service.access.ProfileAccess;
import com.migrator.app.service.access.ProjectAccess;
import com.migrator.app.service.connection.ConnectionService;
import com.migrator.app.service.migration.source.SourceHandle;
import com.migrator.app.service.migration.source.SourceReaders;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ProfileService {

    private final MigrationProfileRepository profileRepository;
    private final ProjectAccess projectAccess;
    private final ProfileAccess profileAccess;
    private final ProfileMemberRepository profileMemberRepository;
    private final UserRepository userRepository;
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
    private final ConnectionService connectionService;
    private final AuthenticatedUser authenticatedUser;
    private final NullAwareBeanUtils nullAwareBeanUtils;
    private final String className = this.getClass().getName();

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
        DbConnection destination =
                connectionService.requireReachableConnection(projectId, req.getDestinationConnectionId());
        assertNameAvailable(projectId, req.getName(), req.getId());

        MigrationProfile profile;
        boolean connectionsChanged = false;
        boolean isNew = req.getId() == null;
        if (isNew) {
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
            connectionsChanged = profile.getSourceKind() != SourceKind.valueOf(req.getSourceKind())
                    || !Objects.equals(
                            profile.getSourceConnectionId(), req.getSourceConnectionId())
                    || !Objects.equals(
                            profile.getExcelSourceId(), req.getExcelSourceId())
                    || !profile.getDestinationConnectionId().equals(req.getDestinationConnectionId());
        }

        nullAwareBeanUtils.copyProperties(req, profile, "code");
        // An unstated flag means "whatever suits this destination", which is on for production. It
        // is resolved here rather than left to the column default so that repointing a profile at a
        // production database re-arms approval, and so an API client that omits the field cannot
        // quietly disarm it. Sending false explicitly still turns it off, production or not.
        profile.setApprovalRequired(req.getApprovalRequired() == null
                ? destination.isProduction()
                : req.getApprovalRequired());
        profile.setSourceKind(SourceKind.valueOf(req.getSourceKind()));
        // Only one of these is ever set, and the other is cleared rather than left behind: a stale
        // connection id on an Excel profile is a value something will eventually read and believe.
        profile.setSourceConnectionId(SourceKind.valueOf(req.getSourceKind()).isDatabase() ? req.getSourceConnectionId() : null);
        profile.setExcelSourceId(SourceKind.valueOf(req.getSourceKind()).isDatabase() ? null : req.getExcelSourceId());

        if (KeyStrategy.valueOf(req.getKeyStrategy()) == KeyStrategy.FROM_SOURCE_COLUMN)
            throw new BadRequestException("Taking the key from a source column is not executable yet. "
                    + "Choose destination-generated or derived keys.");
        profile.setKeyStrategy(KeyStrategy.valueOf(req.getKeyStrategy()));

        if (connectionsChanged) {
            columnRuleService.deleteForProfile(profile.getId());
            sourceJoinService.deleteForProfile(profile.getId());
            columnMappingRepository.deleteAllByProfile(profile.getId());
            tableMappingRepository.deleteAllByProfile(profile.getId());
            // Nothing is mapped anymore, so it cannot be runnable either.
            profile.setStatus(ProfileStatus.DRAFT);
            profile.setVersion(profile.getVersion() + 1);
        }

        Long profileId = profileRepository.save(profile).getId();
        // Without this, anyone who is not the project's creator would create a profile and
        // immediately stop being able to see it.
        if (isNew) {
            assignMember(profileId, authenticatedUser.getId());
        }
        return profileId;
    }

    public List<DropdownRes> listMembers(Long projectId, Long profileId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        requireProfile(projectId, profileId);
        return profileMapper.getProfileMembers(profileId);
    }

    @Transactional
    public Long saveMember(Long projectId, Long profileId, Long userId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        requireProfile(projectId, profileId);
        EntityLookupUtil.existsByIdOrThrow(userRepository, userId, "User");
        assignMember(profileId, userId);
        return userId;
    }

    @Transactional
    public Boolean removeMember(Long projectId, Long profileId, Long userId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        requireProfile(projectId, profileId);
        profileMemberRepository.deleteByProfileAndUser(profileId, userId);
        return true;
    }

    /** Idempotent: re-assigning somebody already on the profile is not an error. */
    @Transactional
    public void assignMember(Long profileId, Long userId) {
        if (userId == null || profileMemberRepository.isAssigned(userId, profileId)) {
            return;
        }
        profileMemberRepository.save(ProfileMember.builder()
                .profileId(profileId)
                .userId(userId)
                .build());
    }

    public PaginatedRes<ProfileRes> listProfiles(Long projectId, ProfileFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");

        Long userId = authenticatedUser.getId();
        return PaginatedResHandler.getPaginatedData(profileMapper.getProfiles(projectId, req.getStatus(), req.getConnectionId(), req.getSearchValue(), userId, profileAccess.reachesAllProfiles(projectId), req.getPagination()));
    }

    /** The profile with its table mappings - what the wizard loads when it opens. */
    public ProfileRes getProfileDetail(Long projectId, Long id) {
        MigrationProfile profile = requireProfile(projectId, id);
        return profileMapper.getProfileById(profile.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Migration profile not found."));
    }

    public List<String> getActivationBlockers(Long projectId, Long id) {
        MigrationProfile profile = requireProfile(projectId, id);
        return activationBlockers(profile, listTableMappings(profile));
    }

    /** Runnable profiles, for the migration launcher in later slices. */
    public List<DropdownRes> listProfileOptions(Long projectId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");
        return profileMapper.getProfileOptions(projectId);
    }

    @Transactional
    public Long duplicateProfile(Long projectId, Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationProfile source = requireProfile(projectId, id);

        MigrationProfile mappedMigrationProfile = nullAwareBeanUtils.copyForInsert(source, MigrationProfile::new, "projectId", "code", "name", "status", "version");
        mappedMigrationProfile.setProjectId(projectId);
        mappedMigrationProfile.setCode(nextAvailableCode(projectId, source.getCode()));
        mappedMigrationProfile.setName(nextAvailableName(projectId, source.getName()));
        mappedMigrationProfile.setStatus(ProfileStatus.DRAFT);
        mappedMigrationProfile.setVersion(1);
        MigrationProfile copy = profileRepository.save(mappedMigrationProfile);

        // Column mappings hang off table mappings, whose ids are new - so the old-to-new id map is
        // built as the tables are copied and used to re-point the columns.
        Map<Long, Long> tableIdByOriginal = new HashMap<>();
        for (ProfileTableMapping original : tableMappingRepository.findByProfile(source.getId())) {
            ProfileTableMapping mappedProfileTableMapping = nullAwareBeanUtils.copyForInsert(original, ProfileTableMapping::new, "profileId");
            mappedProfileTableMapping.setProfileId(copy.getId());
            ProfileTableMapping copied = tableMappingRepository.save(mappedProfileTableMapping);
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
            ProfileColumnMapping mappedProfileColumnMapping = nullAwareBeanUtils.copyForInsert(original, ProfileColumnMapping::new, "tableMappingId", "profileId");
            mappedProfileColumnMapping.setTableMappingId(newTableId);
            mappedProfileColumnMapping.setProfileId(copy.getId());
            ProfileColumnMapping copied = columnMappingRepository.save(mappedProfileColumnMapping);
            columnIdByOriginal.put(original.getId(), copied.getId());
        }
        columnRuleService.copyForProfile(source.getId(), copy.getId(), columnIdByOriginal);
        sourceJoinService.copyForProfile(source.getId(), copy.getId(), tableIdByOriginal);

        return copy.getId();
    }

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
                                TableMappingRes.builder()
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

    public SourceHandle sourceOf(MigrationProfile profile) {
        if (profile.getSourceKind().isDatabase()) {
            return SourceHandle.ofDatabase(EntityLookupUtil.findByIdOrThrow(
                    dbConnectionRepository, profile.getSourceConnectionId(), "Source connection"));
        }
        return SourceHandle.ofExcel(EntityLookupUtil.findByIdOrThrow(
                excelSourceRepository, profile.getExcelSourceId(), "Uploaded workbook"));
    }

    private void assertSourceValid(Long projectId, ProfileReq req) {
        if (req.getSourceKind() == null) {
            throw new BadRequestException("Say what this profile reads from.");
        }
        if (SourceKind.valueOf(req.getSourceKind()).isDatabase()) {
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

    /**
     * Loads a profile, refusing one from another project and one whose connections the caller
     * cannot reach. All three fail the same way a missing row does - whether it exists somewhere
     * the caller cannot see is not their business.
     */
    public MigrationProfile requireProfile(Long projectId, Long id) {
        projectAccess.assertCanAccess(projectId);
        // A profile that reads production and writes development belongs to whoever was given
        // it, not to whoever can reach both databases independently.
        profileAccess.assertCanReach(projectId, id);
        return loadProfile(projectId, id);
    }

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
            TableMappingRes mappedTableMappingRes = nullAwareBeanUtils.copy(mapping, TableMappingRes::new);
            mappedTableMappingRes.setColumnCount(count[0]);
            mappedTableMappingRes.setIncludedColumnCount(count[1]);
            mappedTableMappingRes.setEffectiveKeyStrategy(mapping.getKeyStrategy() == null
                            ? profile.getKeyStrategy() : mapping.getKeyStrategy());
            mappedTableMappingRes.setSourceJoins(joins.getOrDefault(mapping.getId(), List.of()));
            result.add(mappedTableMappingRes);
        }
        return result;
    }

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
