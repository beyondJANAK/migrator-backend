package com.migrator.app.dto.req.profile;

import com.migrator.app.core.annotation.ValidEnum;
import com.migrator.app.enums.profile.RuleSeverity;
import com.migrator.app.enums.profile.ValidationRuleType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ValidationRuleReq {

    private Long id;

    @NotNull
    @ValidEnum(enumClass = ValidationRuleType.class)
    private String ruleType;

    @NotNull
    @ValidEnum(enumClass = RuleSeverity.class)
    private String severity = "ERROR";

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
