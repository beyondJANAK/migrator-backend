package com.migrator.app.service.profile;

import com.migrator.app.core.exception.BadRequestException;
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

/**
 * The three kinds of rule that hang off a column mapping: foreign-key lookups (§11),
 * transformations (§12) and validations (§13).
 *
 * <p>Split out of {@link MappingService} because they share a shape and a lifecycle rather than
 * because they share a screen: each is a child of exactly one column mapping, each is replaced
 * wholesale when that mapping is saved, and each has to be cleared when it is deleted. Keeping
 * that in one place is what stops a fourth rule type being added later and quietly leaking rows
 * on delete.</p>
 *
 * <p>None of these endpoints exist on their own. Rules travel nested inside the column mapping,
 * saved in the same request and the same transaction - a separate endpoint would allow a mapping
 * to be saved as a LOOKUP with no rule to resolve it, which is a profile that passes validation
 * and cannot run.</p>
 */
@Service
@RequiredArgsConstructor
public class ColumnRuleService {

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

        if (row.getMappingType() == ColumnMappingType.LOOKUP) {
            assertLookupValid(row.getLookup(), column);
        }
        for (TransformationReq step : orEmpty(row.getTransformations())) {
            assertTransformationValid(step, column);
        }
        for (ValidationRuleReq rule : orEmpty(row.getValidations())) {
            assertValidationValid(rule, column);
        }
    }

    /**
     * Replaces one column mapping's rules with what was submitted.
     *
     * <p>Delete-then-insert rather than a diff. These rows have no identity worth preserving - a
     * transformation is its type and its two arguments - and the pipeline's order is the list's
     * order, so matching ids up would buy nothing but a harder-to-follow method. The column
     * mapping above them keeps its id, which is what matters: that is the anchor everything else
     * hangs from.</p>
     */
    public void replaceRules(Long profileId, Long columnMappingId, ColumnMappingReq row) {
        lookupRuleRepository.deleteAllByColumnMapping(columnMappingId);
        transformationRepository.deleteAllByColumnMapping(columnMappingId);
        validationRuleRepository.deleteAllByColumnMapping(columnMappingId);

        // A lookup rule left behind on a mapping that is no longer a LOOKUP would be dead
        // configuration that the next reader has to work out is unreachable.
        if (row.getMappingType() == ColumnMappingType.LOOKUP && row.getLookup() != null) {
            LookupRuleReq lookup = row.getLookup();
            boolean queries = lookup.getResolveVia().queriesDestination();
            lookupRuleRepository.save(ProfileLookupRule.builder()
                    .columnMappingId(columnMappingId)
                    .profileId(profileId)
                    .resolveVia(lookup.getResolveVia())
                    .sourceEntity(blankToNull(lookup.getSourceEntity()))
                    // Cleared rather than kept when the rule resolves through the identity map: a
                    // table and match column left behind describe a query nothing will ever run,
                    // and the next reader has to work out that they are dead.
                    .lookupSchema(queries ? blankToNull(lookup.getLookupSchema()) : null)
                    .lookupTable(queries ? blankToNull(lookup.getLookupTable()) : null)
                    .matchColumn(queries ? blankToNull(lookup.getMatchColumn()) : null)
                    .returnColumn(queries ? blankToNull(lookup.getReturnColumn()) : null)
                    .onMissing(lookup.getOnMissing())
                    .defaultValue(lookup.getDefaultValue())
                    .cacheResults(lookup.isCacheResults())
                    .build());
        }

        List<ProfileTransformation> steps = new ArrayList<>();
        int order = 0;
        for (TransformationReq step : orEmpty(row.getTransformations())) {
            steps.add(ProfileTransformation.builder()
                    .columnMappingId(columnMappingId)
                    .profileId(profileId)
                    .transformationType(step.getTransformationType())
                    // The list's position is the pipeline position; the client does not send one,
                    // because two sources of truth for an order can only disagree.
                    .sequenceOrder(order++)
                    .pattern(step.getPattern())
                    .replacement(step.getReplacement())
                    .expression(blankToNull(step.getExpression()))
                    .enabled(step.isEnabled())
                    .build());
        }
        transformationRepository.saveAll(steps);

        List<ProfileValidationRule> rules = new ArrayList<>();
        for (ValidationRuleReq rule : orEmpty(row.getValidations())) {
            rules.add(ProfileValidationRule.builder()
                    .columnMappingId(columnMappingId)
                    .profileId(profileId)
                    .ruleType(rule.getRuleType())
                    .severity(rule.getSeverity())
                    .pattern(blankToNull(rule.getPattern()))
                    .minValue(blankToNull(rule.getMinValue()))
                    .maxValue(blankToNull(rule.getMaxValue()))
                    .message(blankToNull(rule.getMessage()))
                    .enabled(rule.isEnabled())
                    .build());
        }
        validationRuleRepository.saveAll(rules);
    }

    /**
     * Copies a profile's rules onto a duplicate of it (§5 "Duplicate").
     *
     * <p>{@code columnIdByOriginal} maps each original column mapping's id to its copy's, because
     * the copies are new rows with new ids and a rule pointing at the original would silently
     * attach itself to the profile that was duplicated - editing one profile would then change the
     * other. A rule whose column is not in the map is dropped rather than orphaned.</p>
     */
    public void copyForProfile(Long sourceProfileId, Long targetProfileId,
                               Map<Long, Long> columnIdByOriginal) {
        List<ProfileLookupRule> lookups = new ArrayList<>();
        for (ProfileLookupRule rule : lookupRuleRepository.findByProfile(sourceProfileId)) {
            Long target = columnIdByOriginal.get(rule.getColumnMappingId());
            if (target == null) {
                continue;
            }
            lookups.add(ProfileLookupRule.builder()
                    .columnMappingId(target)
                    .profileId(targetProfileId)
                    .resolveVia(rule.getResolveVia())
                    .sourceEntity(rule.getSourceEntity())
                    .lookupSchema(rule.getLookupSchema())
                    .lookupTable(rule.getLookupTable())
                    .matchColumn(rule.getMatchColumn())
                    .returnColumn(rule.getReturnColumn())
                    .onMissing(rule.getOnMissing())
                    .defaultValue(rule.getDefaultValue())
                    .cacheResults(rule.isCacheResults())
                    .build());
        }
        lookupRuleRepository.saveAll(lookups);

        List<ProfileTransformation> steps = new ArrayList<>();
        for (ProfileTransformation step : transformationRepository.findByProfile(sourceProfileId)) {
            Long target = columnIdByOriginal.get(step.getColumnMappingId());
            if (target == null) {
                continue;
            }
            steps.add(ProfileTransformation.builder()
                    .columnMappingId(target)
                    .profileId(targetProfileId)
                    .transformationType(step.getTransformationType())
                    .sequenceOrder(step.getSequenceOrder())
                    .pattern(step.getPattern())
                    .replacement(step.getReplacement())
                    .expression(step.getExpression())
                    .enabled(step.isEnabled())
                    .build());
        }
        transformationRepository.saveAll(steps);

        List<ProfileValidationRule> rules = new ArrayList<>();
        for (ProfileValidationRule rule : validationRuleRepository.findByProfile(sourceProfileId)) {
            Long target = columnIdByOriginal.get(rule.getColumnMappingId());
            if (target == null) {
                continue;
            }
            rules.add(ProfileValidationRule.builder()
                    .columnMappingId(target)
                    .profileId(targetProfileId)
                    .ruleType(rule.getRuleType())
                    .severity(rule.getSeverity())
                    .pattern(rule.getPattern())
                    .minValue(rule.getMinValue())
                    .maxValue(rule.getMaxValue())
                    .message(rule.getMessage())
                    .enabled(rule.isEnabled())
                    .build());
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
            lookups.put(rule.getColumnMappingId(), toRes(rule));
        }

        Map<Long, List<TransformationRes>> transformations = new HashMap<>();
        for (ProfileTransformation step : transformationRepository.findByProfile(profileId)) {
            transformations.computeIfAbsent(step.getColumnMappingId(), key -> new ArrayList<>())
                    .add(toRes(step));
        }

        Map<Long, List<ValidationRuleRes>> validations = new HashMap<>();
        for (ProfileValidationRule rule : validationRuleRepository.findByProfile(profileId)) {
            validations.computeIfAbsent(rule.getColumnMappingId(), key -> new ArrayList<>())
                    .add(toRes(rule));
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

    // --- validation -----------------------------------------------------------------------------

    private void assertLookupValid(LookupRuleReq lookup, String column) {
        if (lookup == null) {
            throw new BadRequestException(
                    "Mapping for " + column + " looks up its value but has no lookup rule.");
        }
        if (lookup.getOnMissing() == LookupMissingAction.SKIP_ROW || lookup.getOnMissing() == LookupMissingAction.CREATE_MISSING)
            throw new BadRequestException("This lookup action is not executable yet. Choose fail, default or null.");
        if (lookup.getResolveVia().queriesDestination()) {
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
        if (lookup.getResolveVia() == ResolveVia.IDENTITY_MAP
                && lookup.getOnMissing() == LookupMissingAction.CREATE_MISSING) {
            throw new BadRequestException("The lookup on " + column + " cannot create a missing "
                    + lookup.getSourceEntity().trim() + ": through the identity map the parent is "
                    + "written by its own table mapping. Make sure that mapping runs first, or "
                    + "choose what to do when it has not.");
        }

        if (lookup.getOnMissing() == LookupMissingAction.USE_DEFAULT
                && (lookup.getDefaultValue() == null || lookup.getDefaultValue().isBlank())) {
            throw new BadRequestException("Lookup for " + column
                    + " falls back to a default value but none is set.");
        }
    }

    private void assertTransformationValid(TransformationReq step, String column) {
        TransformationType type = step.getTransformationType();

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
        ValidationRuleType type = rule.getRuleType();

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

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String blankToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private <T> List<T> orEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }

    // --- mapping to responses --------------------------------------------------------------------

    private LookupRuleRes toRes(ProfileLookupRule rule) {
        return LookupRuleRes.builder()
                .id(rule.getId())
                .resolveVia(rule.getResolveVia())
                .sourceEntity(rule.getSourceEntity())
                .lookupSchema(rule.getLookupSchema())
                .lookupTable(rule.getLookupTable())
                .matchColumn(rule.getMatchColumn())
                .returnColumn(rule.getReturnColumn())
                .onMissing(rule.getOnMissing())
                .defaultValue(rule.getDefaultValue())
                .cacheResults(rule.isCacheResults())
                .build();
    }

    private TransformationRes toRes(ProfileTransformation step) {
        return TransformationRes.builder()
                .id(step.getId())
                .transformationType(step.getTransformationType())
                .sequenceOrder(step.getSequenceOrder())
                .pattern(step.getPattern())
                .replacement(step.getReplacement())
                .expression(step.getExpression())
                .enabled(step.isEnabled())
                .build();
    }

    private ValidationRuleRes toRes(ProfileValidationRule rule) {
        return ValidationRuleRes.builder()
                .id(rule.getId())
                .ruleType(rule.getRuleType())
                .severity(rule.getSeverity())
                .pattern(rule.getPattern())
                .minValue(rule.getMinValue())
                .maxValue(rule.getMaxValue())
                .message(rule.getMessage())
                .enabled(rule.isEnabled())
                .build();
    }
}
