package com.migrator.app.service.profile;

import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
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
import com.migrator.app.repo.profile.ProfileColumnMappingRepository;
import com.migrator.app.repo.profile.ProfileTableMappingRepository;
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

/**
 * Table and column mapping (Project_Requirement.md §8, §9) - the substance of a migration profile.
 *
 * <p>Both mappings are saved as a <b>whole list</b>. The screen edits a grid, and a grid that
 * reorders rows and drops two of them would otherwise have to issue an unordered mix of creates,
 * updates and deletes and hope none failed halfway, leaving a profile in a state neither the user
 * nor the server intended. Rows arriving with an id are updated in place - which is what preserves
 * the column mappings hanging off a table mapping - rows without one are created, and anything
 * absent from the list is deleted.</p>
 *
 * <p>Auto-mapping (§8, §9, and §25's "smart features") never writes. It returns proposals with a
 * confidence score and the screen decides; a guess that saved itself would afterwards be
 * indistinguishable from a decision the user made, which is exactly the distinction that matters
 * when a run writes to the wrong table.</p>
 */
@Service
@RequiredArgsConstructor
public class MappingService {

    /** Guards against a mapping request that would take the profile past anything workable. */
    private static final int MAX_TABLE_MAPPINGS = 500;
    private static final int MAX_COLUMN_MAPPINGS = 500;

    private final ProfileTableMappingRepository tableMappingRepository;
    private final ProfileColumnMappingRepository columnMappingRepository;
    private final ProfileService profileService;
    private final ConnectionService connectionService;
    private final ColumnRuleService columnRuleService;
    private final NameMatcher nameMatcher;
    private final TypeCompatibility typeCompatibility;
    private final String className = this.getClass().getName();

    // --- table mappings -----------------------------------------------------------------------

    public List<TableMappingRes> listTableMappings(Long projectId, Long profileId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        MigrationProfile profile = profileService.requireProfile(projectId, profileId);
        return profileService.listTableMappings(profile.getId());
    }

    /** Replaces the profile's table mapping with the submitted list. */
    @Transactional
    public List<TableMappingRes> saveTableMappings(Long projectId, Long profileId,
                                                   TableMappingsReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        MigrationProfile profile = profileService.requireProfile(projectId, profileId);
        List<TableMappingReq> submitted = req.getMappings();

        if (submitted.size() > MAX_TABLE_MAPPINGS) {
            throw new BadRequestException("A profile may map at most " + MAX_TABLE_MAPPINGS + " tables.");
        }
        assertDistinctTablePairs(submitted);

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
            mapping.setSourceSchema(blankToNull(row.getSourceSchema()));
            mapping.setSourceTable(row.getSourceTable().trim());
            mapping.setDestinationSchema(blankToNull(row.getDestinationSchema()));
            mapping.setDestinationTable(row.getDestinationTable().trim());
            mapping.setIncluded(row.isIncluded());
            assertWriteModeValid(row);
            mapping.setWriteMode(row.getWriteMode());
            mapping.setKeyColumns(blankToNull(row.getKeyColumns()));
            mapping.setDuplicateAction(row.getDuplicateAction());
            mapping.setResetSequence(row.isResetSequence());
            mapping.setDetectDuplicateRows(row.isDetectDuplicateRows());
            mapping.setValidateForeignKeys(row.isValidateForeignKeys());
            // The list's own order is the execution order - the screen reorders by dragging rows,
            // and a separate number the user also has to keep straight would only disagree with it.
            mapping.setExecutionOrder(order++);
            keptIds.add(tableMappingRepository.save(mapping).getId());
        }

        // Anything the client did not send back is gone, along with the columns under it.
        for (ProfileTableMapping stale : existing) {
            if (!keptIds.contains(stale.getId())) {
                columnRuleService.deleteForTableMapping(stale.getId());
                columnMappingRepository.deleteAllByTableMapping(stale.getId());
                tableMappingRepository.deletePermanentlyById(stale.getId());
            }
        }

        profileService.bumpVersion(profile);
        return profileService.listTableMappings(profile.getId());
    }

    /** Drops one table mapping and the column work beneath it. */
    @Transactional
    public Boolean deleteTableMapping(Long projectId, Long profileId, Long tableMappingId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        MigrationProfile profile = profileService.requireProfile(projectId, profileId);
        ProfileTableMapping mapping = requireTableMapping(profile.getId(), tableMappingId);

        columnRuleService.deleteForTableMapping(mapping.getId());
        columnMappingRepository.deleteAllByTableMapping(mapping.getId());
        tableMappingRepository.deletePermanentlyById(mapping.getId());
        profileService.bumpVersion(profile);
        return true;
    }

    /**
     * §8 "Auto Mapping". Pairs every source table with the destination table whose name is closest,
     * one destination per source: assignments are made best-score-first across the whole grid
     * rather than greedily per row, so a strong match is not stolen by a weaker row that happened
     * to be considered earlier.
     */
    public List<TableMappingSuggestionRes> suggestTableMappings(Long projectId, Long profileId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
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
            suggestions.add(TableMappingSuggestionRes.builder()
                    .sourceSchema(source.getSchemaName())
                    .sourceTable(source.getTableName())
                    .estimatedRows(source.getEstimatedRows())
                    .destinationSchema(match == null ? null : match.getSchemaName())
                    .destinationTable(match == null ? null : match.getTableName())
                    .confidence(match == null ? 0
                            : nameMatcher.score(source.getTableName(), match.getTableName()))
                    .alreadyMapped(mapped.contains(source.getTableName().toLowerCase()))
                    .build());
        }
        return suggestions;
    }

    // --- column mappings ----------------------------------------------------------------------

    public List<ColumnMappingRes> listColumnMappings(Long projectId, Long profileId,
                                                     Long tableMappingId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        MigrationProfile profile = profileService.requireProfile(projectId, profileId);
        requireTableMapping(profile.getId(), tableMappingId);
        return withRules(profile.getId(), columnMappingRepository.findByTableMapping(tableMappingId));
    }

    /** Replaces one table mapping's column mapping with the submitted list. */
    @Transactional
    public List<ColumnMappingRes> saveColumnMappings(Long projectId, Long profileId, Long tableMappingId,
                                                     ColumnMappingsReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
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
        submitted.forEach(columnRuleService::assertRulesValid);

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

    /**
     * §9 "Auto Mapping". Produces a proposal for <b>every</b> destination column, matched or not -
     * the point is to show what the destination still needs, and omitting the unmatched ones would
     * hide precisely the columns requiring a decision.
     */
    public List<ColumnMappingSuggestionRes> suggestColumnMappings(Long projectId, Long profileId,
                                                                  Long tableMappingId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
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
            suggestions.add(ColumnMappingSuggestionRes.builder()
                    .destinationColumn(destination.getColumnName())
                    .destinationDataType(destination.getDataType())
                    .destinationNullable(destination.isNullable())
                    .destinationPrimaryKey(destination.isPrimaryKey())
                    .ordinalPosition(destination.getOrdinalPosition())
                    .sourceColumn(match == null ? null : match.getColumnName())
                    .sourceDataType(match == null ? null : match.getDataType())
                    .confidence(match == null ? 0
                            : nameMatcher.score(destination.getColumnName(), match.getColumnName()))
                    // With no source there is nothing to be incompatible with, so an unmatched
                    // column is reported compatible rather than flagged twice for one problem.
                    .typeCompatible(match == null
                            || typeCompatibility.isCompatible(match.getDataType(), destination.getDataType()))
                    .alreadyMapped(mapped.contains(destination.getColumnName().toLowerCase()))
                    .build());
        }
        return suggestions;
    }

    // --- internals ---------------------------------------------------------------------------

    /** Scores one candidate pairing; {@code left} and {@code right} are indices into the two lists. */
    @FunctionalInterface
    private interface PairScorer {
        int score(int left, int right);
    }

    /**
     * One-to-one assignment, best score first.
     *
     * <p>Returns, for each left-hand item, the index of the right-hand item it was given, or -1.
     * Sorting every candidate pair and taking them in order is what stops a mediocre match
     * consuming a name that a later row needed - the classic failure of matching row by row, where
     * {@code customer_id} claims {@code id} and leaves the real {@code id} column unmapped. It is
     * not an optimal assignment (that would be Hungarian), but the difference only shows up in
     * ties, and a proposal is being reviewed by a person either way.</p>
     */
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

    /**
     * §10 - UPDATE and UPSERT have to be told which columns identify an existing row.
     *
     * <p>Refused rather than defaulted to the primary key. A table keyed on something the source
     * does not carry - a generated id, most often - would then match nothing and update nothing,
     * or worse, match on a column that happens to be named {@code id} and rewrite the wrong rows.
     * There is no safe guess here, so the profile has to say.</p>
     */
    private void assertWriteModeValid(TableMappingReq row) {
        if (row.getWriteMode().requiresKeyColumns() && isBlank(row.getKeyColumns())) {
            throw new BadRequestException(row.getSourceTable() + " is set to "
                    + row.getWriteMode().getLabel().toLowerCase()
                    + ", which needs the columns that identify an existing row.");
        }
        // §13's duplicate-row check compares source rows by the same key, so it needs one too.
        if (row.isDetectDuplicateRows() && isBlank(row.getKeyColumns())) {
            throw new BadRequestException("Duplicate detection on " + row.getSourceTable()
                    + " needs the columns that make a row unique.");
        }
    }

    /**
     * Attaches each column mapping's lookup, transformations and validations.
     *
     * <p>The rules are loaded for the whole <b>profile</b> in three queries and indexed, rather
     * than fetched per column: a forty-column table would otherwise cost a hundred and twenty
     * round trips to render one grid.</p>
     */
    private List<ColumnMappingRes> withRules(Long profileId, List<ProfileColumnMapping> mappings) {
        ColumnRuleService.RuleBundle rules = columnRuleService.loadForProfile(profileId);
        return mappings.stream().map(mapping -> {
            ColumnMappingRes res = toRes(mapping);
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
     * The same check across table mappings, which is where it actually matters.
     *
     * <p>Two mappings may write to the same destination table - that is what fanning several
     * sources into one table means, and it is legitimate. What is not legitimate is both of them
     * claiming the same destination <em>column</em>: each pass writes its own value and the last
     * one to run wins, so the migrated data depends on execution order. Nothing downstream catches
     * it; the run succeeds and the column is quietly wrong.</p>
     *
     * <p>Only included mappings on both sides are considered, so parking a column on one mapping
     * to hand it to another is a one-step change rather than a deadlock where neither can be saved
     * while the other still claims it.</p>
     */
    private void assertNotClaimedElsewhere(Long profileId, ProfileTableMapping tableMapping,
                                           List<ColumnMappingReq> submitted) {
        List<ProfileTableMapping> siblings = tableMappingRepository.findByProfile(profileId).stream()
                .filter(ProfileTableMapping::isIncluded)
                .filter(candidate -> !candidate.getId().equals(tableMapping.getId()))
                .filter(candidate -> sameDestination(candidate, tableMapping))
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
                throw new BadRequestException(("%s is already mapped by %s -> %s. A destination "
                        + "column can only be filled from one place, otherwise which value lands "
                        + "depends on the order the tables run in.")
                        .formatted(row.getDestinationColumn(), owner.getSourceTable(),
                                owner.getDestinationTable()));
            }
        }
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
        switch (row.getMappingType()) {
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

    private List<String> splitCsv(String value) {
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .toList();
    }

    /**
     * Copies the request onto the entity. Fields the current type does not read are still written
     * through, so switching a mapping to Constant to try something and switching back does not
     * silently lose the column that was there.
     */
    private void apply(ProfileColumnMapping mapping, ColumnMappingReq row) {
        mapping.setDestinationColumn(row.getDestinationColumn().trim());
        mapping.setDestinationDataType(blankToNull(row.getDestinationDataType()));
        mapping.setSourceColumn(blankToNull(row.getSourceColumn()));
        mapping.setSourceDataType(blankToNull(row.getSourceDataType()));
        mapping.setMappingType(row.getMappingType());
        mapping.setIncluded(row.isIncluded());
        mapping.setConstantValue(row.getConstantValue());
        mapping.setSourceColumns(blankToNull(row.getSourceColumns()));
        mapping.setSeparator(row.getSeparator());
        mapping.setSplitIndex(row.getSplitIndex());
        mapping.setExpression(blankToNull(row.getExpression()));
        mapping.setDefaultValue(row.getDefaultValue());
        mapping.setBlankAsNull(row.isBlankAsNull());
        mapping.setDestinationNullable(row.isDestinationNullable());
        mapping.setDestinationPrimaryKey(row.isDestinationPrimaryKey());
        mapping.setOrdinalPosition(row.getOrdinalPosition());
    }

    /**
     * Empty string and null mean the same thing for these fields, and a form sends whichever it
     * feels like - normalising here keeps every read from having to check both.
     */
    private String blankToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private ColumnMappingRes toRes(ProfileColumnMapping mapping) {
        return ColumnMappingRes.builder()
                .id(mapping.getId())
                .tableMappingId(mapping.getTableMappingId())
                .destinationColumn(mapping.getDestinationColumn())
                .destinationDataType(mapping.getDestinationDataType())
                .sourceColumn(mapping.getSourceColumn())
                .sourceDataType(mapping.getSourceDataType())
                .mappingType(mapping.getMappingType())
                .included(mapping.isIncluded())
                .constantValue(mapping.getConstantValue())
                .sourceColumns(mapping.getSourceColumns())
                .separator(mapping.getSeparator())
                .splitIndex(mapping.getSplitIndex())
                .expression(mapping.getExpression())
                .defaultValue(mapping.getDefaultValue())
                .blankAsNull(mapping.isBlankAsNull())
                .destinationNullable(mapping.isDestinationNullable())
                .destinationPrimaryKey(mapping.isDestinationPrimaryKey())
                .ordinalPosition(mapping.getOrdinalPosition())
                .build();
    }
}
