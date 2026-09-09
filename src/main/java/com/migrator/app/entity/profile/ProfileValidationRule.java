package com.migrator.app.entity.profile;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.profile.RuleSeverity;
import com.migrator.app.enums.profile.ValidationRuleType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@Entity
@Table(name = "profile_validation_rules")
@AllArgsConstructor
@NoArgsConstructor
public class ProfileValidationRule extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "profile_validation_rule_seq_gen", sequenceName = "profile_validation_rule_seq", allocationSize = 1)
    @GeneratedValue(generator = "profile_validation_rule_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "column_mapping_id", nullable = false)
    private Long columnMappingId;

    /** Denormalized so a profile's rules can be cleared in one query. */
    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    @Column(name = "rule_type", nullable = false, length = 30)
    @Enumerated(EnumType.STRING)
    private ValidationRuleType ruleType;

    @Column(name = "severity", nullable = false, length = 10)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private RuleSeverity severity = RuleSeverity.ERROR;

    /** Regular expression, allowed-value list, or {@code table.column} - per rule type. */
    @Column(name = "pattern", length = 1000)
    private String pattern;

    /** Lower bound, as text so one column serves numbers, dates and lengths alike. */
    @Column(name = "min_value", length = 100)
    private String minValue;

    @Column(name = "max_value", length = 100)
    private String maxValue;

    /**
     * What the failed-records report says about this row. Optional - the engine writes a decent
     * default - but a rule that can explain itself in the user's own words is worth far more to
     * whoever has to fix the data.
     */
    @Column(name = "message", length = 300)
    private String message;

    @Column(name = "enabled", nullable = false)
    @Builder.Default
    private boolean enabled = true;
}
