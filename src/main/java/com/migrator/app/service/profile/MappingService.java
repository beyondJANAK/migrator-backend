package com.migrator.app.service.profile;

import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.common.NullAwareBeanUtils;
import com.migrator.app.dto.req.profile.ColumnMappingReq;
import com.migrator.app.dto.req.profile.ColumnMappingsReq;
import com.migrator.app.dto.req.profile.TableMappingReq;
import com.migrator.app.dto.req.profile.TableMappingsReq;
import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.connection.SchemaTableRes;
import com.migrator.app.dto.res.profile.ColumnMappingRes;
import com.migrator.app.dto.res.profile.ColumnMappingSuggestionRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.dto.res.profile.TableMappingSuggestionRes;
import com.migrator.app.entity.profile.MigrationProfile;
import com.migrator.app.entity.profile.ProfileColumnMapping;
import com.migrator.app.entity.profile.ProfileTableMapping;
import com.migrator.app.enums.profile.ColumnMappingType;
import com.migrator.app.enums.profile.DuplicateAction;
import com.migrator.app.enums.profile.KeyStrategy;
import com.migrator.app.enums.profile.ResolvePhase;
import com.migrator.app.enums.profile.ResolveVia;
import com.migrator.app.enums.profile.WriteMode;
import com.migrator.app.repo.profile.ProfileColumnMappingRepository;
import com.migrator.app.repo.profile.ProfileTableMappingRepository;
import com.migrator.app.service.access.ProjectAccess;
import com.migrator.app.service.connection.ConnectionService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static com.migrator.app.core.utils.common.StringUtils.blankToNull;
import static com.migrator.app.core.utils.common.StringUtils.isBlank;
import static com.migrator.app.core.utils.common.StringUtils.normaliseCsv;
import static com.migrator.app.core.utils.common.StringUtils.splitCsv;

@Service
@RequiredArgsConstructor
public class MappingService {

    /** Guards against a mapping request that would take the profile past anything workable. */
    private static final int MAX_TABLE_MAPPINGS = 500;
    private static final int MAX_COLUMN_MAPPINGS = 500;

    private final ProfileTableMappingRepository tableMappingRepository;
    private final ProjectAccess projectAccess;
    private final ProfileColumnMappingRepository columnMappingRepository;
    private final ProfileService profileService;
    private final ConnectionService connectionService;
    private final ColumnRuleService columnRuleService;
    private final SourceJoinService sourceJoinService;
    private final NameMatcher nameMatcher;
    private final TypeCompatibility typeCompatibility;
    private final NullAwareBeanUtils nullAwareBeanUtils;
    private final String className = this.getClass().getName();

    public List<TableMappingRes> listTableMappings(Long projectId, Long profileId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationProfile profile = profileService.requireProfile(projectId, profileId);
        return profileService.listTableMappings(profile);
    }

    /** Replaces the profile's table mapping with the submitted list. */
    @Transactional
    public List<TableMappingRes> saveTableMappings(Long projectId, Long profileId,
                                                   TableMappingsReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationProfile profile = profileService.requireProfile(projectId, profileId);
        List<TableMappingReq> submitted = req.getMappings();

        if (submitted.size() > MAX_TABLE_MAPPINGS) {
            throw new BadRequestException("A profile may map at most " + MAX_TABLE_MAPPINGS + " tables.");
        }
        assertDistinctTablePairs(submitted);
        // Everything is checked before anything is written, so a rejected list leaves the profile
        // exactly as it was rather than half-applied.
        submitted.forEach(this::assertWriteModeValid);
        submitted.forEach(this::assertFilterValid);
        submitted.forEach(row -> assertIdentityValid(row, profile));
        Function<String, List<SchemaColumnRes>> sourceColumns =
                sourceColumnResolver(projectId, profile.getSourceConnectionId());
        submitted.forEach(row -> sourceJoinService.assertJoinsValid(row, sourceColumns));
        assertEntitiesAgree(submitted);

        List<ProfileTableMapping> existing = tableMappingRepository.findByProfile(profile.getId());
        Set<Long> keptIds = new HashSet<>();

        int order = 0;
        for (TableMappingReq row : submitted) {
            ProfileTableMapping mapping;
            if (row.getId() == null) {
                mapping = ProfileTableMapping.builder().profileId(profile.getId()).build();
            } else {
                mapping = existing.stream()
                        .filter(candidate -> candidate.getId().equals(row.getId()))
                        .findFirst()
                        .orElseThrow(() -> new ResourceNotFoundException("Table mapping not found."));
            }
            nullAwareBeanUtils.copyProperties(row, mapping);
            mapping.setSourceSchema(blankToNull(row.getSourceSchema()));
            mapping.setSourceTable(row.getSourceTable().trim());
            mapping.setDestinationSchema(blankToNull(row.getDestinationSchema()));
            mapping.setDestinationTable(row.getDestinationTable().trim());
            mapping.setWriteMode(WriteMode.valueOf(row.getWriteMode()));
            mapping.setKeyColumns(blankToNull(row.getKeyColumns()));
            mapping.setDuplicateAction(DuplicateAction.valueOf(row.getDuplicateAction()));
            // The list's own order is the execution order - the screen reorders by dragging rows,
            // and a separate number the user also has to keep straight would only disagree with it.
            mapping.setExecutionOrder(order++);
            mapping.setLogicalEntity(blankToNull(row.getLogicalEntity()));
            mapping.setSourceBusinessKey(normaliseCsv(row.getSourceBusinessKey()));
            mapping.setKeyStrategy(row.getKeyStrategy() == null ? null : KeyStrategy.valueOf(row.getKeyStrategy()));
            mapping.setKeySourceColumn(blankToNull(row.getKeySourceColumn()));
            mapping.setFilterCondition(blankToNull(row.getFilterCondition()));

            Long savedId = tableMappingRepository.save(mapping).getId();
            // Joins are written in the same transaction as the mapping they widen: column mappings
            // name their columns by alias, so a mapping saved without them describes a source that
            // does not exist.
            sourceJoinService.replaceJoins(profile.getId(), savedId, row);
            keptIds.add(savedId);
        }

        // Anything the client did not send back is gone, along with the columns under it.
        for (ProfileTableMapping stale : existing) {
            if (!keptIds.contains(stale.getId())) {
                columnRuleService.deleteForTableMapping(stale.getId());
                sourceJoinService.deleteForTableMapping(stale.getId());
                columnMappingRepository.deleteAllByTableMapping(stale.getId());
                tableMappingRepository.deletePermanentlyById(stale.getId());
            }
        }

        profileService.bumpVersion(profile);
        return profileService.listTableMappings(profile);
    }

    /** Drops one table mapping and the column work beneath it. */
    @Transactional
    public Boolean deleteTableMapping(Long projectId, Long profileId, Long tableMappingId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationProfile profile = profileService.requireProfile(projectId, profileId);
        ProfileTableMapping mapping = requireTableMapping(profile.getId(), tableMappingId);

        columnRuleService.deleteForTableMapping(mapping.getId());
        sourceJoinService.deleteForTableMapping(mapping.getId());
        columnMappingRepository.deleteAllByTableMapping(mapping.getId());
        tableMappingRepository.deletePermanentlyById(mapping.getId());
        profileService.bumpVersion(profile);
        return true;
    }

    public List<TableMappingSuggestionRes> suggestTableMappings(Long projectId, Long profileId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationProfile profile = profileService.requireProfile(projectId, profileId);

        List<SchemaTableRes> sources = connectionService.listTables(
                projectId, profile.getSourceConnectionId());
        List<SchemaTableRes> destinations = connectionService.listTables(
                projectId, profile.getDestinationConnectionId());

        Set<String> mapped = new HashSet<>();
        for (ProfileTableMapping mapping : tableMappingRepository.findByProfile(profile.getId())) {
            mapped.add(mapping.getSourceTable().toLowerCase());
        }

        int[] chosen = assign(sources.size(), destinations.size(),
                (s, d) -> nameMatcher.score(sources.get(s).getTableName(), destinations.get(d).getTableName()));

        List<TableMappingSuggestionRes> suggestions = new ArrayList<>();
        for (int s = 0; s < sources.size(); s++) {
            SchemaTableRes source = sources.get(s);
            SchemaTableRes match = chosen[s] < 0 ? null : destinations.get(chosen[s]);
            suggestions.add(new TableMappingSuggestionRes(
                    source.getSchemaName(),
                    source.getTableName(),
                    source.getEstimatedRows(),
                    match == null ? null : match.getSchemaName(),
                    match == null ? null : match.getTableName(),
                    match == null ? 0
                            : nameMatcher.score(source.getTableName(), match.getTableName()),
                    mapped.contains(source.getTableName().toLowerCase())));
        }
        return suggestions;
    }

    public List<ColumnMappingRes> listColumnMappings(Long projectId, Long profileId,
                                                     Long tableMappingId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationProfile profile = profileService.requireProfile(projectId, profileId);
        requireTableMapping(profile.getId(), tableMappingId);
        return withRules(profile.getId(), columnMappingRepository.findByTableMapping(tableMappingId));
    }

    /** Replaces one table mapping's column mapping with the submitted list. */
    @Transactional
    public List<ColumnMappingRes> saveColumnMappings(Long projectId, Long profileId, Long tableMappingId,
                                                     ColumnMappingsReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationProfile profile = profileService.requireProfile(projectId, profileId);
        ProfileTableMapping tableMapping = requireTableMapping(profile.getId(), tableMappingId);
        List<ColumnMappingReq> submitted = req.getMappings();

        if (submitted.size() > MAX_COLUMN_MAPPINGS) {
            throw new BadRequestException("A table may map at most " + MAX_COLUMN_MAPPINGS + " columns.");
        }
        assertDistinctDestinationColumns(submitted);
        assertNotClaimedElsewhere(profile.getId(), tableMapping, submitted);
        // Everything is checked before anything is written, so a rejected grid leaves the profile
        // exactly as it was rather than half-applied.
        submitted.forEach(this::assertMappingComplete);
        submitted.forEach(this::assertResolvePhaseValid);
        submitted.forEach(columnRuleService::assertRulesValid);
        assertLookupEntitiesDeclared(profile.getId(), submitted);

        List<ProfileColumnMapping> existing = columnMappingRepository.findByTableMapping(tableMapping.getId());
        Set<Long> keptIds = new HashSet<>();

        for (ColumnMappingReq row : submitted) {
            ProfileColumnMapping mapping;
            if (row.getId() == null) {
                mapping = ProfileColumnMapping.builder()
                        .tableMappingId(tableMapping.getId())
                        .profileId(profile.getId())
                        .build();
            } else {
                mapping = existing.stream()
                        .filter(candidate -> candidate.getId().equals(row.getId()))
                        .findFirst()
                        .orElseThrow(() -> new ResourceNotFoundException("Column mapping not found."));
            }
            apply(mapping, row);
            Long savedId = columnMappingRepository.save(mapping).getId();
            // Rules are saved in the same transaction as the mapping they belong to: a column
            // stored as a LOOKUP with its rule written separately could be left unresolvable by
            // any failure in between.
            columnRuleService.replaceRules(profile.getId(), savedId, row);
            keptIds.add(savedId);
        }

        for (ProfileColumnMapping stale : existing) {
            if (!keptIds.contains(stale.getId())) {
                columnRuleService.deleteForColumnMapping(stale.getId());
                columnMappingRepository.deletePermanentlyById(stale.getId());
            }
        }

        profileService.bumpVersion(profile);
        return withRules(profile.getId(), columnMappingRepository.findByTableMapping(tableMapping.getId()));
    }

    public Map<Long, List<ColumnMappingRes>> columnsByTableMapping(Long profileId) {
        Map<Long, List<ProfileColumnMapping>> byTable = new HashMap<>();
        for (ProfileColumnMapping mapping : columnMappingRepository.findByProfile(profileId)) {
            byTable.computeIfAbsent(mapping.getTableMappingId(), key -> new ArrayList<>())
                    .add(mapping);
        }

        Map<Long, List<ColumnMappingRes>> result = new HashMap<>();
        ColumnRuleService.RuleBundle rules = columnRuleService.loadForProfile(profileId);
        byTable.forEach((tableMappingId, mappings) -> result.put(tableMappingId,
                mappings.stream().map(mapping -> {
                    ColumnMappingRes res = nullAwareBeanUtils.copy(mapping, ColumnMappingRes::new);
                    res.setLookup(rules.lookupFor(mapping.getId()));
                    res.setTransformations(rules.transformationsFor(mapping.getId()));
                    res.setValidations(rules.validationsFor(mapping.getId()));
                    return res;
                }).toList()));
        return result;
    }

    public List<ColumnMappingSuggestionRes> suggestColumnMappings(Long projectId, Long profileId,
                                                                  Long tableMappingId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        MigrationProfile profile = profileService.requireProfile(projectId, profileId);
        ProfileTableMapping tableMapping = requireTableMapping(profile.getId(), tableMappingId);

        List<SchemaColumnRes> sources = connectionService.listColumns(
                projectId, profile.getSourceConnectionId(), tableMapping.getSourceTable());
        List<SchemaColumnRes> destinations = connectionService.listColumns(
                projectId, profile.getDestinationConnectionId(), tableMapping.getDestinationTable());

        Set<String> mapped = new HashSet<>();
        for (ProfileColumnMapping mapping : columnMappingRepository.findByTableMapping(tableMapping.getId())) {
            mapped.add(mapping.getDestinationColumn().toLowerCase());
        }

        int[] chosen = assign(destinations.size(), sources.size(),
                (d, s) -> nameMatcher.score(destinations.get(d).getColumnName(), sources.get(s).getColumnName()));

        List<ColumnMappingSuggestionRes> suggestions = new ArrayList<>();
        for (int d = 0; d < destinations.size(); d++) {
            SchemaColumnRes destination = destinations.get(d);
            SchemaColumnRes match = chosen[d] < 0 ? null : sources.get(chosen[d]);
            suggestions.add(new ColumnMappingSuggestionRes(
                    destination.getColumnName(),
                    destination.getDataType(),
                    destination.isNullable(),
                    destination.isPrimaryKey(),
                    destination.getOrdinalPosition(),
                    match == null ? null : match.getColumnName(),
                    match == null ? null : match.getDataType(),
                    match == null ? 0
                            : nameMatcher.score(destination.getColumnName(), match.getColumnName()),
                    match == null
                            || typeCompatibility.isCompatible(match.getDataType(), destination.getDataType()),
                    mapped.contains(destination.getColumnName().toLowerCase())));
        }
        return suggestions;
    }

    /** Scores one candidate pairing; {@code left} and {@code right} are indices into the two lists. */
    @FunctionalInterface
    private interface PairScorer {
        int score(int left, int right);
    }

    private int[] assign(int leftCount, int rightCount, PairScorer scorer) {
        int[] chosen = new int[leftCount];
        Arrays.fill(chosen, -1);

        record Candidate(int left, int right, int score) {}
        List<Candidate> candidates = new ArrayList<>();
        for (int left = 0; left < leftCount; left++) {
            for (int right = 0; right < rightCount; right++) {
                int score = scorer.score(left, right);
                if (nameMatcher.isMatch(score)) {
                    candidates.add(new Candidate(left, right, score));
                }
            }
        }
        candidates.sort(Comparator.comparingInt(Candidate::score).reversed());

        Set<Integer> usedRight = new HashSet<>();
        for (Candidate candidate : candidates) {
            if (chosen[candidate.left()] == -1 && usedRight.add(candidate.right())) {
                chosen[candidate.left()] = candidate.right();
            }
        }
        return chosen;
    }

    private void assertWriteModeValid(TableMappingReq row) {
        if (WriteMode.valueOf(row.getWriteMode()).requiresKeyColumns() && isBlank(row.getKeyColumns())) {
            throw new BadRequestException(row.getSourceTable() + " is set to "
                    + WriteMode.valueOf(row.getWriteMode()).getLabel().toLowerCase()
                    + ", which needs the columns that identify an existing row.");
        }

        if (row.isDetectDuplicateRows() && isBlank(row.getKeyColumns())) {
            throw new BadRequestException("Duplicate detection on " + row.getSourceTable()
                    + " needs the columns that make a row unique.");
        }
    }

    private void assertIdentityValid(TableMappingReq row, MigrationProfile profile) {
        boolean hasEntity = !isBlank(row.getLogicalEntity());
        boolean hasKey = !isBlank(row.getSourceBusinessKey());

        if (hasEntity && !hasKey) {
            throw new BadRequestException(row.getSourceTable() + " is declared as \""
                    + row.getLogicalEntity().trim() + "\" but has no business key, so nothing can "
                    + "resolve a reference to it. Name the source columns that identify one of them.");
        }
        if (hasKey && !hasEntity) {
            throw new BadRequestException("The business key on " + row.getSourceTable()
                    + " identifies an entity that has not been named. Give it a logical entity, "
                    + "or clear the key.");
        }
        if (hasEntity && !row.getLogicalEntity().trim().matches("[A-Za-z][A-Za-z0-9_ -]*")) {
            throw new BadRequestException("\"" + row.getLogicalEntity().trim()
                    + "\" is not an entity name. Use a word for the thing itself, like customer.");
        }

        KeyStrategy strategy = row.getKeyStrategy() == null
                ? profile.getKeyStrategy() : KeyStrategy.valueOf(row.getKeyStrategy());

        if (strategy == KeyStrategy.FROM_SOURCE_COLUMN)
            throw new BadRequestException("This key strategy is not executable yet. Choose destination-generated, derived or explicitly mapped source keys.");
        if (strategy == KeyStrategy.FROM_SOURCE_COLUMN && isBlank(row.getKeySourceColumn())) {
            throw new BadRequestException(row.getSourceTable()
                    + " takes its key from a source column but does not say which one.");
        }
        if (strategy.requiresBusinessKey() && !hasKey) {
            throw new BadRequestException(row.getSourceTable() + " derives its key from the "
                    + "business key, so it needs one - and a logical entity to derive it under.");
        }
        // The two say the same thing about the same table, and disagreeing is not a preference:
        // one of them decides what is written and the other decides what everything else expects
        // to find there.
        if (strategy == KeyStrategy.PRESERVE_SOURCE && !WriteMode.valueOf(row.getWriteMode()).carriesSourceIds()) {
            throw new BadRequestException(row.getSourceTable() + " is set to keep the source's key "
                    + "but writes with " + WriteMode.valueOf(row.getWriteMode()).getLabel().toLowerCase()
                    + ", which lets the destination assign one. Use insert with existing IDs, or "
                    + "let the destination generate the key.");
        }
        if (strategy != KeyStrategy.PRESERVE_SOURCE && WriteMode.valueOf(row.getWriteMode()).carriesSourceIds()) {
            throw new BadRequestException(row.getSourceTable() + " inserts with the source's IDs, "
                    + "so its key strategy has to be \"" + KeyStrategy.PRESERVE_SOURCE.getLabel()
                    + "\".");
        }
    }

    private void assertEntitiesAgree(List<TableMappingReq> submitted) {
        Map<String, TableMappingReq> first = new HashMap<>();
        for (TableMappingReq row : submitted) {
            if (isBlank(row.getLogicalEntity())) {
                continue;
            }
            String entity = row.getLogicalEntity().trim().toLowerCase();
            TableMappingReq previous = first.putIfAbsent(entity, row);
            if (previous == null) {
                continue;
            }
            if (splitCsv(previous.getSourceBusinessKey()).size()
                    != splitCsv(row.getSourceBusinessKey()).size()) {
                throw new BadRequestException(("%s and %s both produce \"%s\" but identify it by a "
                        + "different number of columns (%s versus %s). A reference to the entity "
                        + "matches on the whole key, so the two have to line up.")
                        .formatted(previous.getSourceTable(), row.getSourceTable(),
                                row.getLogicalEntity().trim(),
                                previous.getSourceBusinessKey(), row.getSourceBusinessKey()));
            }
        }
    }

    private void assertResolvePhaseValid(ColumnMappingReq row) {
        if (ResolvePhase.valueOf(row.getResolvePhase()) != ResolvePhase.DEFERRED || !row.isIncluded()) {
            return;
        }
        if (!row.isDestinationNullable()) {
            throw new BadRequestException(row.getDestinationColumn() + " cannot be filled after the "
                    + "row is written, because the destination will not accept a null in it in the "
                    + "meantime. Only a nullable column can be deferred.");
        }
        if (ColumnMappingType.valueOf(row.getMappingType()) != ColumnMappingType.LOOKUP
                && ColumnMappingType.valueOf(row.getMappingType()) != ColumnMappingType.DIRECT) {
            throw new BadRequestException("Deferring " + row.getDestinationColumn()
                    + " only makes sense for a value that references another row. A "
                    + row.getMappingType().toLowerCase()
                    + " mapping can be written with the row.");
        }
    }

    private void assertLookupEntitiesDeclared(Long profileId, List<ColumnMappingReq> submitted) {
        Set<String> wanted = new HashSet<>();
        for (ColumnMappingReq row : submitted) {
            if (row.isIncluded() && row.getLookup() != null
                    && ResolveVia.IDENTITY_MAP.name().equals(row.getLookup().getResolveVia())
                    && !isBlank(row.getLookup().getSourceEntity())) {
                wanted.add(row.getLookup().getSourceEntity().trim().toLowerCase());
            }
        }
        if (wanted.isEmpty()) {
            return;
        }

        Set<String> declared = new HashSet<>();
        for (ProfileTableMapping mapping : tableMappingRepository.findByProfile(profileId)) {
            if (mapping.getLogicalEntity() != null) {
                declared.add(mapping.getLogicalEntity().trim().toLowerCase());
            }
        }
        wanted.removeAll(declared);
        if (!wanted.isEmpty()) {
            throw new BadRequestException("Nothing in this profile produces "
                    + String.join(", ", wanted) + ". Name the entity on the table mapping that "
                    + "writes it before resolving references to it.");
        }
    }

    /** Comma-separated columns, stored with one spacing so two identical keys read as identical. */

    private List<ColumnMappingRes> withRules(Long profileId, List<ProfileColumnMapping> mappings) {
        ColumnRuleService.RuleBundle rules = columnRuleService.loadForProfile(profileId);
        return mappings.stream().map(mapping -> {
            ColumnMappingRes res = nullAwareBeanUtils.copy(mapping, ColumnMappingRes::new);
            res.setLookup(rules.lookupFor(mapping.getId()));
            res.setTransformations(rules.transformationsFor(mapping.getId()));
            res.setValidations(rules.validationsFor(mapping.getId()));
            return res;
        }).toList();
    }

    private ProfileTableMapping requireTableMapping(Long profileId, Long tableMappingId) {
        ProfileTableMapping mapping = EntityLookupUtil.findByIdOrThrow(
                tableMappingRepository, tableMappingId, "Table mapping");
        if (!mapping.getProfileId().equals(profileId)) {
            throw new ResourceNotFoundException("Table mapping not found.");
        }
        return mapping;
    }

    /**
     * The same source table may appear more than once - fanning one table into two destinations is
     * legitimate - but the same <i>pair</i> twice is not: it would migrate every row of it twice.
     */
    private void assertDistinctTablePairs(List<TableMappingReq> submitted) {
        Set<String> seen = new HashSet<>();
        for (TableMappingReq row : submitted) {
            String pair = row.getSourceTable().trim().toLowerCase()
                    + " -> " + row.getDestinationTable().trim().toLowerCase();
            if (!seen.add(pair)) {
                throw new BadRequestException("The same table pair is mapped twice: " + pair + ".");
            }
        }
    }

    /** A destination column has exactly one answer; two rows for it would be undefined behaviour. */
    private void assertDistinctDestinationColumns(List<ColumnMappingReq> submitted) {
        Set<String> seen = new HashSet<>();
        for (ColumnMappingReq row : submitted) {
            String column = row.getDestinationColumn().trim().toLowerCase();
            if (!seen.add(column)) {
                throw new BadRequestException("The column " + row.getDestinationColumn()
                        + " is mapped more than once.");
            }
        }
    }

    /**
     * Two mappings may fill the same destination column only when neither can reach the other's rows.
     *
     * <p>The contention this prevents is real but narrower than "the same column twice": it is two
     * mappings writing the same destination <em>row</em>, where the value that survives is decided
     * by the order the tables happen to run in. Only UPDATE and UPSERT can touch a row another
     * mapping wrote - an insert always creates its own, and this profile's duplicate handling is
     * limited to failing or skipping, never overwriting.</p>
     *
     * <p>So ten lookup tables inserting into one reference table, or a UK and a US customer table
     * inserting into one, are not contention at all. They are the ordinary way one destination
     * table is filled from several sources, and refusing them left no way to express it.</p>
     */
    private void assertNotClaimedElsewhere(Long profileId, ProfileTableMapping tableMapping,
                                           List<ColumnMappingReq> submitted) {
        List<ProfileTableMapping> siblings = tableMappingRepository.findByProfile(profileId).stream()
                .filter(ProfileTableMapping::isIncluded)
                .filter(candidate -> !candidate.getId().equals(tableMapping.getId()))
                .filter(candidate -> sameDestination(candidate, tableMapping))
                .filter(candidate -> canReachAnotherMappingsRows(candidate, tableMapping))
                .toList();
        if (siblings.isEmpty()) {
            return;
        }

        Map<String, ProfileTableMapping> claimed = new HashMap<>();
        for (ProfileTableMapping sibling : siblings) {
            columnMappingRepository.findByTableMapping(sibling.getId()).stream()
                    .filter(ProfileColumnMapping::isIncluded)
                    .forEach(existing -> claimed.putIfAbsent(
                            existing.getDestinationColumn().trim().toLowerCase(), sibling));
        }

        for (ColumnMappingReq row : submitted) {
            if (!row.isIncluded()) {
                continue;
            }
            ProfileTableMapping owner = claimed.get(row.getDestinationColumn().trim().toLowerCase());
            if (owner != null) {
                throw new BadRequestException(("%s is already mapped by %s -> %s, and one of the two "
                        + "writes with %s. A mapping that can update an existing row shares that row "
                        + "with the other, so which value lands would depend on the order they run "
                        + "in.")
                        .formatted(row.getDestinationColumn(), owner.getSourceTable(),
                                owner.getDestinationTable(),
                                updatingModeOf(owner, tableMapping).getLabel().toLowerCase()));
            }
        }
    }

    /** True when either mapping writes in a mode that can land on a row the other one wrote. */
    private boolean canReachAnotherMappingsRows(ProfileTableMapping left, ProfileTableMapping right) {
        return writesOverExistingRows(left) || writesOverExistingRows(right);
    }

    private boolean writesOverExistingRows(ProfileTableMapping mapping) {
        return mapping.getWriteMode() != null && mapping.getWriteMode().requiresKeyColumns();
    }

    /** Whichever of the pair is the updating one - the reason the pairing is refused. */
    private WriteMode updatingModeOf(ProfileTableMapping owner, ProfileTableMapping current) {
        return writesOverExistingRows(owner) ? owner.getWriteMode() : current.getWriteMode();
    }

    /**
     * A filter is pasted into the read, so it must be a predicate and nothing else.
     *
     * <p>What is refused is only what could end the statement and begin another - a semicolon, or a
     * comment marker that would hide the rest of the line. The predicate itself is not parsed: the
     * source database is the only thing that knows whether the columns exist and the types compare,
     * and a half-written SQL parser here would reject valid filters while missing invalid ones.</p>
     */
    private void assertFilterValid(TableMappingReq row) {
        String filter = blankToNull(row.getFilterCondition());
        if (filter == null) {
            return;
        }
        if (filter.indexOf(';') >= 0 || filter.contains("--") || filter.contains("/*")) {
            throw new BadRequestException("The filter on " + row.getSourceTable()
                    + " may only be a condition. Remove any semicolon or comment from it.");
        }
    }

    /**
     * Reads a source table's columns once per save, and gives up quietly.
     *
     * <p>A profile is edited far more often than its source database is reachable - over VPN, on a
     * laptop, against a server that is down for the evening. Failing the save would make the editor
     * unusable exactly when somebody is trying to prepare work for later, so an unreadable table
     * returns no columns and the checks that need them are skipped. Preflight and the dry run ask
     * the same questions again against a live connection.</p>
     */
    private Function<String, List<SchemaColumnRes>> sourceColumnResolver(Long projectId,
                                                                        Long connectionId) {
        if (connectionId == null) {
            return table -> List.of();
        }
        Map<String, List<SchemaColumnRes>> cache = new HashMap<>();
        return table -> cache.computeIfAbsent(table.toLowerCase(), name -> {
            try {
                return connectionService.listColumns(projectId, connectionId, table);
            } catch (RuntimeException e) {
                return List.of();
            }
        });
    }

    /** Same destination table, treating an unset schema as the connection's default. */
    private boolean sameDestination(ProfileTableMapping left, ProfileTableMapping right) {
        return equalsIgnoreCaseOrNull(left.getDestinationSchema(), right.getDestinationSchema())
                && equalsIgnoreCaseOrNull(left.getDestinationTable(), right.getDestinationTable());
    }

    private boolean equalsIgnoreCaseOrNull(String left, String right) {
        if (left == null || left.isBlank()) {
            return right == null || right.isBlank();
        }
        return left.equalsIgnoreCase(right);
    }

    /**
     * Checks only the fields the chosen type actually reads, and only for included mappings - a
     * skipped column is allowed to be half-configured, which is what lets someone park a mapping
     * they have not finished thinking about instead of deleting it.
     */
    private void assertMappingComplete(ColumnMappingReq row) {
        if (!row.isIncluded()) {
            return;
        }
        String column = row.getDestinationColumn();
        switch (ColumnMappingType.valueOf(row.getMappingType())) {
            case DIRECT -> requireValue(row.getSourceColumn(), column, "a source column");
            case CONSTANT -> {
                if (row.getConstantValue() == null) {
                    throw new BadRequestException("Mapping for " + column + " needs a constant value.");
                }
            }
            case MERGE -> {
                requireValue(row.getSourceColumns(), column, "the source columns to merge");
                if (splitCsv(row.getSourceColumns()).size() < 2) {
                    throw new BadRequestException("Mapping for " + column
                            + " merges fewer than two columns - use a direct mapping instead.");
                }
            }
            case SPLIT -> {
                requireValue(row.getSourceColumn(), column, "a source column");
                requireValue(row.getSeparator(), column, "a delimiter to split on");
                if (row.getSplitIndex() == null || row.getSplitIndex() < 0) {
                    throw new BadRequestException("Mapping for " + column
                            + " needs which part of the split to take.");
                }
            }
            case EXPRESSION -> requireValue(row.getExpression(), column, "an expression");
        }
    }

    private void requireValue(String value, String column, String what) {
        if (value == null || value.isBlank()) {
            throw new BadRequestException("Mapping for " + column + " needs " + what + ".");
        }
    }

    /**
     * Copies the request onto the entity. Fields the current type does not read are still written
     * through, so switching a mapping to Constant to try something and switching back does not
     * silently lose the column that was there.
     */
    private void apply(ProfileColumnMapping mapping, ColumnMappingReq row) {
        nullAwareBeanUtils.copyProperties(row, mapping);
        mapping.setDestinationColumn(row.getDestinationColumn().trim());
        mapping.setDestinationDataType(blankToNull(row.getDestinationDataType()));
        mapping.setSourceColumn(blankToNull(row.getSourceColumn()));
        mapping.setSourceDataType(blankToNull(row.getSourceDataType()));
        mapping.setMappingType(ColumnMappingType.valueOf(row.getMappingType()));
        mapping.setSourceColumns(blankToNull(row.getSourceColumns()));
        mapping.setExpression(blankToNull(row.getExpression()));
        mapping.setResolvePhase(ResolvePhase.valueOf(row.getResolvePhase()));
    }

    /**
     * Empty string and null mean the same thing for these fields, and a form sends whichever it
     * feels like - normalising here keeps every read from having to check both.
     */

}
