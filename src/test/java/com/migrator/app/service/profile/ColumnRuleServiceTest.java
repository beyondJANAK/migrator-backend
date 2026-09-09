package com.migrator.app.service.profile;

import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.dto.req.profile.ColumnMappingReq;
import com.migrator.app.dto.req.profile.LookupRuleReq;
import com.migrator.app.dto.req.profile.TransformationReq;
import com.migrator.app.dto.req.profile.ValidationRuleReq;
import com.migrator.app.enums.profile.ColumnMappingType;
import com.migrator.app.enums.profile.LookupMissingAction;
import com.migrator.app.enums.profile.RuleSeverity;
import com.migrator.app.enums.profile.TransformationType;
import com.migrator.app.enums.profile.ValidationRuleType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ColumnRuleServiceTest {

    private final ColumnRuleService service = new ColumnRuleService(null, null, null, null);

    private ColumnMappingReq column(ColumnMappingType type) {
        ColumnMappingReq row = new ColumnMappingReq();
        row.setDestinationColumn("country_id");
        row.setMappingType(type.name());
        row.setIncluded(true);
        return row;
    }

    @Test
    @DisplayName("a LOOKUP column with no rule is refused")
    void lookupNeedsARule() {
        assertThrows(BadRequestException.class,
                () -> service.assertRulesValid(column(ColumnMappingType.LOOKUP)));
    }

    @Test
    @DisplayName("a complete lookup rule is accepted")
    void completeLookupIsFine() {
        ColumnMappingReq row = column(ColumnMappingType.LOOKUP);
        LookupRuleReq lookup = new LookupRuleReq();
        lookup.setLookupTable("countries");
        lookup.setMatchColumn("code");
        lookup.setReturnColumn("id");
        lookup.setOnMissing(LookupMissingAction.FAIL_ROW.name());
        row.setLookup(lookup);

        assertDoesNotThrow(() -> service.assertRulesValid(row));
    }

    @Test
    @DisplayName("falling back to a default with no default set is refused")
    void useDefaultNeedsADefault() {
        ColumnMappingReq row = column(ColumnMappingType.LOOKUP);
        LookupRuleReq lookup = new LookupRuleReq();
        lookup.setLookupTable("countries");
        lookup.setMatchColumn("code");
        lookup.setReturnColumn("id");
        lookup.setOnMissing(LookupMissingAction.USE_DEFAULT.name());
        row.setLookup(lookup);

        assertThrows(BadRequestException.class, () -> service.assertRulesValid(row));
    }

    @Test
    @DisplayName("a skipped column may be half-configured")
    void skippedColumnsAreNotChecked() {
        ColumnMappingReq row = column(ColumnMappingType.LOOKUP);
        row.setIncluded(false);

        assertDoesNotThrow(() -> service.assertRulesValid(row));
    }

    @Test
    @DisplayName("SUBSTRING needs whole numbers, not text")
    void substringArgumentsMustBeNumbers() {
        ColumnMappingReq row = column(ColumnMappingType.DIRECT);
        row.setSourceColumn("name");
        TransformationReq step = new TransformationReq();
        step.setTransformationType(TransformationType.SUBSTRING.name());
        step.setPattern("0");
        step.setReplacement("three");
        row.setTransformations(List.of(step));

        assertThrows(BadRequestException.class, () -> service.assertRulesValid(row));

        step.setReplacement("3");
        assertDoesNotThrow(() -> service.assertRulesValid(row));
    }

    @Test
    @DisplayName("a custom expression step needs an expression")
    void customExpressionNeedsAnExpression() {
        ColumnMappingReq row = column(ColumnMappingType.DIRECT);
        TransformationReq step = new TransformationReq();
        step.setTransformationType(TransformationType.CUSTOM_EXPRESSION.name());
        row.setTransformations(List.of(step));

        assertThrows(BadRequestException.class, () -> service.assertRulesValid(row));
    }

    @Test
    @DisplayName("a foreign key rule has to name a table and a column")
    void foreignKeyRuleNeedsTableAndColumn() {
        ColumnMappingReq row = column(ColumnMappingType.DIRECT);
        ValidationRuleReq rule = new ValidationRuleReq();
        rule.setRuleType(ValidationRuleType.FOREIGN_KEY.name());
        rule.setSeverity(RuleSeverity.ERROR.name());
        rule.setPattern("countries");
        row.setValidations(List.of(rule));

        assertThrows(BadRequestException.class, () -> service.assertRulesValid(row));

        rule.setPattern("countries.id");
        assertDoesNotThrow(() -> service.assertRulesValid(row));
    }

    @Test
    @DisplayName("a range rule needs at least one bound")
    void rangeNeedsABound() {
        ColumnMappingReq row = column(ColumnMappingType.DIRECT);
        ValidationRuleReq rule = new ValidationRuleReq();
        rule.setRuleType(ValidationRuleType.RANGE.name());
        rule.setSeverity(RuleSeverity.WARNING.name());
        row.setValidations(List.of(rule));

        assertThrows(BadRequestException.class, () -> service.assertRulesValid(row));

        rule.setMinValue("0");
        assertDoesNotThrow(() -> service.assertRulesValid(row));
    }

    @Test
    @DisplayName("rules with no arguments to give are accepted as they are")
    void argumentlessRulesAreFine() {
        ColumnMappingReq row = column(ColumnMappingType.DIRECT);
        ValidationRuleReq required = new ValidationRuleReq();
        required.setRuleType(ValidationRuleType.REQUIRED.name());
        required.setSeverity(RuleSeverity.ERROR.name());
        TransformationReq trim = new TransformationReq();
        trim.setTransformationType(TransformationType.TRIM.name());
        row.setValidations(List.of(required));
        row.setTransformations(List.of(trim));

        assertDoesNotThrow(() -> service.assertRulesValid(row));
    }
}
