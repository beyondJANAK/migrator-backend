package com.migrator.app.dto.res.profile;

import com.migrator.app.enums.profile.RuleSeverity;
import com.migrator.app.enums.profile.ValidationRuleType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One saved validation rule (§13). */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ValidationRuleRes {

    private Long id;

    private ValidationRuleType ruleType;

    private RuleSeverity severity;

    private String pattern;

    private String minValue;

    private String maxValue;

    private String message;

    private boolean enabled;
}
