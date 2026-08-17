package com.migrator.app.dto.req.profile;

import com.migrator.app.enums.profile.RuleSeverity;
import com.migrator.app.enums.profile.ValidationRuleType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** One check applied to a column's value before its row is written (§13). */
@Getter
@Setter
public class ValidationRuleReq {

    private Long id;

    @NotNull
    private ValidationRuleType ruleType;

    @NotNull
    private RuleSeverity severity = RuleSeverity.ERROR;

    @Size(max = 1000)
    private String pattern;

    @Size(max = 100)
    private String minValue;

    @Size(max = 100)
    private String maxValue;

    /** Optional; the engine writes a sensible default when this is blank. */
    @Size(max = 300)
    private String message;

    private boolean enabled = true;
}
