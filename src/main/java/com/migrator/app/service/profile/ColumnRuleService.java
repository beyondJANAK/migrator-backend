package com.migrator.app.service.profile;

import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.utils.common.NullAwareBeanUtils;
import com.migrator.app.dto.req.profile.ColumnMappingReq;
import com.migrator.app.dto.req.profile.LookupRuleReq;
import com.migrator.app.dto.req.profile.TransformationReq;
import com.migrator.app.dto.req.profile.ValidationRuleReq;
import com.migrator.app.dto.res.profile.LookupRuleRes;
import com.migrator.app.dto.res.profile.TransformationRes;
import com.migrator.app.dto.res.profile.ValidationRuleRes;
import com.migrator.app.entity.profile.ProfileLookupRule;
import com.migrator.app.entity.profile.ProfileTransformation;
import com.migrator.app.entity.profile.ProfileValidationRule;
import com.migrator.app.enums.profile.ColumnMappingType;
import com.migrator.app.enums.profile.LookupMissingAction;
import com.migrator.app.enums.profile.ResolveVia;
import com.migrator.app.enums.profile.RuleSeverity;
import com.migrator.app.enums.profile.TransformationType;
import com.migrator.app.enums.profile.ValidationRuleType;
import com.migrator.app.repo.profile.ProfileLookupRuleRepository;
import com.migrator.app.repo.profile.ProfileTransformationRepository;
import com.migrator.app.repo.profile.ProfileValidationRuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.migrator.app.core.utils.common.CollectionUtils.orEmpty;
import static com.migrator.app.core.utils.common.StringUtils.blankToNull;
import static com.migrator.app.core.utils.common.StringUtils.isBlank;

@Service
@RequiredArgsConstructor
public class ColumnRuleService {

    private final NullAwareBeanUtils nullAwareBeanUtils;

    /** A pipeline longer than this is a program, and belongs in a custom expression. */
    private static final int MAX_TRANSFORMATIONS = 20;
    private static final int MAX_VALIDATIONS = 20;

    private final ProfileLookupRuleRepository lookupRuleRepository;
    private final ProfileTransformationRepository transformationRepository;
    private final ProfileValidationRuleRepository validationRuleRepository;

    /**
     * Checks a column mapping's rules before anything is written, so a rejected grid leaves the
     * profile exactly as it was. Called for every submitted row up front, ahead of the first save.
     */
    public void assertRulesValid(ColumnMappingReq row) {
        // The size guard applies whether or not the column is included: it is there to stop a
        // request producing thousands of rows, which a skipped column can do just as well.
        assertCountsWithinLimits(row);

        if (!row.isIncluded()) {
            // A skipped column may be half-configured - that is what lets someone park a mapping
            // they have not finished thinking about instead of deleting it.
            return;
        }
        String column = row.getDestinationColumn();

        if (ColumnMappingType.valueOf(row.getMappingType()) == ColumnMappingType.LOOKUP) {
            assertLookupValid(row.getLookup(), column);
        }
        for (TransformationReq step : orEmpty(row.getTransformations())) {
            assertTransformationValid(step, column);
        }
        for (ValidationRuleReq rule : orEmpty(row.getValidations())) {
            assertValidationValid(rule, column);
        }
    }

    public void replaceRules(Long profileId, Long columnMappingId, ColumnMappingReq row) {
        lookupRuleRepository.deleteAllByColumnMapping(columnMappingId);
        transformationRepository.deleteAllByColumnMapping(columnMappingId);
        validationRuleRepository.deleteAllByColumnMapping(columnMappingId);

        // A lookup rule left behind on a mapping that is no longer a LOOKUP would be dead
        // configuration that the next reader has to work out is unreachable.
        if (ColumnMappingType.valueOf(row.getMappingType()) == ColumnMappingType.LOOKUP && row.getLookup() != null) {
            LookupRuleReq lookup = row.getLookup();
            boolean queries = ResolveVia.valueOf(lookup.getResolveVia()).queriesDestination();
            lookupRuleRepository.save(ProfileLookupRule.builder()
                    .columnMappingId(columnMappingId)
                    .profileId(profileId)
                    .resolveVia(ResolveVia.valueOf(lookup.getResolveVia()))
                    .sourceEntity(blankToNull(lookup.getSourceEntity()))
                    // Cleared rather than kept when the rule resolves through the identity map: a
                    // table and match column left behind describe a query nothing will ever run,
                    // and the next reader has to work out that they are dead.
                    .lookupSchema(queries ? blankToNull(lookup.getLookupSchema()) : null)
                    .lookupTable(queries ? blankToNull(lookup.getLookupTable()) : null)
                    .matchColumn(queries ? blankToNull(lookup.getMatchColumn()) : null)
                    .returnColumn(queries ? blankToNull(lookup.getReturnColumn()) : null)
                    .onMissing(LookupMissingAction.valueOf(lookup.getOnMissing()))
                    .defaultValue(lookup.getDefaultValue())
                    .cacheResults(lookup.isCacheResults())
                    .build());
        }

        List<ProfileTransformation> steps = new ArrayList<>();
        int order = 0;
        for (TransformationReq step : orEmpty(row.getTransformations())) {
            ProfileTransformation mappedProfileTransformation = nullAwareBeanUtils.copyForInsert(step, ProfileTransformation::new, "columnMappingId", "profileId", "transformationType", "sequenceOrder", "expression");
            mappedProfileTransformation.setColumnMappingId(columnMappingId);
            mappedProfileTransformation.setProfileId(profileId);
            mappedProfileTransformation.setTransformationType(TransformationType.valueOf(step.getTransformationType()));
            mappedProfileTransformation.setSequenceOrder(order++);
            mappedProfileTransformation.setExpression(blankToNull(step.getExpression()));
            steps.add(mappedProfileTransformation);
        }
        transformationRepository.saveAll(steps);

        List<ProfileValidationRule> rules = new ArrayList<>();
        for (ValidationRuleReq rule : orEmpty(row.getValidations())) {
            rules.add(ProfileValidationRule.builder()
                    .columnMappingId(columnMappingId)
                    .profileId(profileId)
                    .ruleType(ValidationRuleType.valueOf(rule.getRuleType()))
                    .severity(RuleSeverity.valueOf(rule.getSeverity()))
                    .pattern(blankToNull(rule.getPattern()))
                    .minValue(blankToNull(rule.getMinValue()))
                    .maxValue(blankToNull(rule.getMaxValue()))
                    .message(blankToNull(rule.getMessage()))
                    .enabled(rule.isEnabled())
                    .build());
        }
        validationRuleRepository.saveAll(rules);
    }

    public void copyForProfile(Long sourceProfileId, Long targetProfileId,
                               Map<Long, Long> columnIdByOriginal) {
        List<ProfileLookupRule> lookups = new ArrayList<>();
        for (ProfileLookupRule rule : lookupRuleRepository.findByProfile(sourceProfileId)) {
            Long target = columnIdByOriginal.get(rule.getColumnMappingId());
            if (target == null) {
                continue;
            }
            ProfileLookupRule mappedProfileLookupRule = nullAwareBeanUtils.copyForInsert(rule, ProfileLookupRule::new, "columnMappingId", "profileId");
            mappedProfileLookupRule.setColumnMappingId(target);
            mappedProfileLookupRule.setProfileId(targetProfileId);
            lookups.add(mappedProfileLookupRule);
        }
        lookupRuleRepository.saveAll(lookups);

        List<ProfileTransformation> steps = new ArrayList<>();
        for (ProfileTransformation step : transformationRepository.findByProfile(sourceProfileId)) {
            Long target = columnIdByOriginal.get(step.getColumnMappingId());
            if (target == null) {
                continue;
            }
            ProfileTransformation mappedProfileTransformation = nullAwareBeanUtils.copyForInsert(step, ProfileTransformation::new, "columnMappingId", "profileId");
            mappedProfileTransformation.setColumnMappingId(target);
            mappedProfileTransformation.setProfileId(targetProfileId);
            steps.add(mappedProfileTransformation);
        }
        transformationRepository.saveAll(steps);

        List<ProfileValidationRule> rules = new ArrayList<>();
        for (ProfileValidationRule rule : validationRuleRepository.findByProfile(sourceProfileId)) {
            Long target = columnIdByOriginal.get(rule.getColumnMappingId());
            if (target == null) {
                continue;
            }
            ProfileValidationRule mappedProfileValidationRule = nullAwareBeanUtils.copyForInsert(rule, ProfileValidationRule::new, "columnMappingId", "profileId");
            mappedProfileValidationRule.setColumnMappingId(target);
            mappedProfileValidationRule.setProfileId(targetProfileId);
            rules.add(mappedProfileValidationRule);
        }
        validationRuleRepository.saveAll(rules);
    }

    /** Clears every rule under one column mapping; called when the mapping itself goes. */
    public void deleteForColumnMapping(Long columnMappingId) {
        lookupRuleRepository.deleteAllByColumnMapping(columnMappingId);
        transformationRepository.deleteAllByColumnMapping(columnMappingId);
        validationRuleRepository.deleteAllByColumnMapping(columnMappingId);
    }

    /** Clears every rule under one table mapping, in three queries rather than three per column. */
    public void deleteForTableMapping(Long tableMappingId) {
        lookupRuleRepository.deleteAllByTableMapping(tableMappingId);
        transformationRepository.deleteAllByTableMapping(tableMappingId);
        validationRuleRepository.deleteAllByTableMapping(tableMappingId);
    }

    public void deleteForProfile(Long profileId) {
        lookupRuleRepository.deleteAllByProfile(profileId);
        transformationRepository.deleteAllByProfile(profileId);
        validationRuleRepository.deleteAllByProfile(profileId);
    }

    /**
     * Every rule for a profile, indexed by column mapping - three queries for the whole grid rather
     * than three per column, which on a forty-column table is the difference between one round trip
     * and a hundred and twenty.
     */
    public RuleBundle loadForProfile(Long profileId) {
        Map<Long, LookupRuleRes> lookups = new HashMap<>();
        for (ProfileLookupRule rule : lookupRuleRepository.findByProfile(profileId)) {
            lookups.put(rule.getColumnMappingId(), nullAwareBeanUtils.copy(rule, LookupRuleRes::new));
        }

        Map<Long, List<TransformationRes>> transformations = new HashMap<>();
        for (ProfileTransformation step : transformationRepository.findByProfile(profileId)) {
            transformations.computeIfAbsent(step.getColumnMappingId(), key -> new ArrayList<>())
                    .add(nullAwareBeanUtils.copy(step, TransformationRes::new));
        }

        Map<Long, List<ValidationRuleRes>> validations = new HashMap<>();
        for (ProfileValidationRule rule : validationRuleRepository.findByProfile(profileId)) {
            validations.computeIfAbsent(rule.getColumnMappingId(), key -> new ArrayList<>())
                    .add(nullAwareBeanUtils.copy(rule, ValidationRuleRes::new));
        }
        return new RuleBundle(lookups, transformations, validations);
    }

    /**
     * A profile's rules, ready to be attached to the column mappings they belong to. Returns empty
     * lists rather than null for a column with none, so the client never has to distinguish "no
     * rules" from "not loaded".
     */
    public record RuleBundle(Map<Long, LookupRuleRes> lookups,
                             Map<Long, List<TransformationRes>> transformations,
                             Map<Long, List<ValidationRuleRes>> validations) {

        public LookupRuleRes lookupFor(Long columnMappingId) {
            return lookups.get(columnMappingId);
        }

        public List<TransformationRes> transformationsFor(Long columnMappingId) {
            return transformations.getOrDefault(columnMappingId, List.of());
        }

        public List<ValidationRuleRes> validationsFor(Long columnMappingId) {
            return validations.getOrDefault(columnMappingId, List.of());
        }
    }

    private void assertLookupValid(LookupRuleReq lookup, String column) {
        if (lookup == null) {
            throw new BadRequestException(
                    "Mapping for " + column + " looks up its value but has no lookup rule.");
        }
        if (LookupMissingAction.valueOf(lookup.getOnMissing()) == LookupMissingAction.SKIP_ROW || LookupMissingAction.valueOf(lookup.getOnMissing()) == LookupMissingAction.CREATE_MISSING)
            throw new BadRequestException("This lookup action is not executable yet. Choose fail, default or null.");
        if (ResolveVia.valueOf(lookup.getResolveVia()).queriesDestination()) {
            requireValue(lookup.getLookupTable(), column, "a table to look the value up in");
            requireValue(lookup.getMatchColumn(), column, "a column to match the source value against");
            requireValue(lookup.getReturnColumn(), column, "a column to bring back");
        } else {
            // The identity map is keyed on the entity and its business key, so the entity is the
            // whole rule - there is no table to search and no column to match on.
            requireValue(lookup.getSourceEntity(), column,
                    "the entity whose key it resolves to");
        }
        // Creating the parent is defined against a destination table; through the identity map
        // there is no table to create it in, only a key that some other mapping has not written yet.
        if (ResolveVia.valueOf(lookup.getResolveVia()) == ResolveVia.IDENTITY_MAP
                && LookupMissingAction.valueOf(lookup.getOnMissing()) == LookupMissingAction.CREATE_MISSING) {
            throw new BadRequestException("The lookup on " + column + " cannot create a missing "
                    + lookup.getSourceEntity().trim() + ": through the identity map the parent is "
                    + "written by its own table mapping. Make sure that mapping runs first, or "
                    + "choose what to do when it has not.");
        }

        if (LookupMissingAction.valueOf(lookup.getOnMissing()) == LookupMissingAction.USE_DEFAULT
                && (lookup.getDefaultValue() == null || lookup.getDefaultValue().isBlank())) {
            throw new BadRequestException("Lookup for " + column
                    + " falls back to a default value but none is set.");
        }
    }

    private void assertTransformationValid(TransformationReq step, String column) {
        TransformationType type = TransformationType.valueOf(step.getTransformationType());

        if (type == TransformationType.CUSTOM_EXPRESSION) {
            requireValue(step.getExpression(), column, "an expression for its custom step");
            return;
        }
        if (type.requiresPattern() && isBlank(step.getPattern())) {
            throw new BadRequestException("The " + type.getLabel() + " step on " + column
                    + " needs a value to work with.");
        }
        if (type.requiresReplacement() && step.getReplacement() == null) {
            throw new BadRequestException("The " + type.getLabel() + " step on " + column
                    + " needs its second value.");
        }
        // SUBSTRING carries two numbers as text, like every other step's arguments. Catching a
        // non-number here beats discovering it on row one of a migration.
        if (type == TransformationType.SUBSTRING) {
            requireWholeNumber(step.getPattern(), column, "the start position");
            requireWholeNumber(step.getReplacement(), column, "the length");
        }
    }

    private void assertValidationValid(ValidationRuleReq rule, String column) {
        ValidationRuleType type = ValidationRuleType.valueOf(rule.getRuleType());

        if (type.requiresPattern() && isBlank(rule.getPattern())) {
            throw new BadRequestException("The " + type.getLabel() + " rule on " + column
                    + " needs a value to check against.");
        }
        if (type == ValidationRuleType.FOREIGN_KEY && !rule.getPattern().contains(".")) {
            throw new BadRequestException("The foreign key rule on " + column
                    + " needs a table and column, written as table.column.");
        }
        if (type.usesMinValue() && type.usesMaxValue()
                && isBlank(rule.getMinValue()) && isBlank(rule.getMaxValue())) {
            throw new BadRequestException("The " + type.getLabel() + " rule on " + column
                    + " needs at least one bound.");
        }
        if (type == ValidationRuleType.MAX_LENGTH) {
            requireWholeNumber(rule.getMaxValue(), column, "the maximum length");
        }
        if (type == ValidationRuleType.MIN_LENGTH) {
            requireWholeNumber(rule.getMinValue(), column, "the minimum length");
        }
    }

    private void assertCountsWithinLimits(ColumnMappingReq row) {
        if (orEmpty(row.getTransformations()).size() > MAX_TRANSFORMATIONS) {
            throw new BadRequestException("A column may have at most " + MAX_TRANSFORMATIONS
                    + " transformation steps.");
        }
        if (orEmpty(row.getValidations()).size() > MAX_VALIDATIONS) {
            throw new BadRequestException("A column may have at most " + MAX_VALIDATIONS
                    + " validation rules.");
        }
    }

    private void requireValue(String value, String column, String what) {
        if (isBlank(value)) {
            throw new BadRequestException("Mapping for " + column + " needs " + what + ".");
        }
    }

    private void requireWholeNumber(String value, String column, String what) {
        try {
            Integer.parseInt(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw new BadRequestException("On " + column + ", " + what + " has to be a whole number.");
        }
    }

}
