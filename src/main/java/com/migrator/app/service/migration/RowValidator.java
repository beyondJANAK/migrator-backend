package com.migrator.app.service.migration;

import com.migrator.app.dto.res.profile.ColumnMappingRes;
import com.migrator.app.dto.res.profile.ValidationRuleRes;
import com.migrator.app.enums.migration.IssueSeverity;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import com.migrator.app.enums.profile.RuleSeverity;
import com.migrator.app.enums.profile.ValidationRuleType;
import com.migrator.app.service.profile.TypeCompatibility;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;

/**
 * Checks one column's transformed value against its rules (Project_Requirement.md §13).
 *
 * <p>Runs on the value <b>after</b> the transformations, which is the thing most often
 * misunderstood about it: a rule that looks broken is usually a transformation doing its job. The
 * order is fixed - resolve, transform, validate - and stating it here as well as in the editor is
 * cheaper than the confusion.</p>
 *
 * <p>Every failure comes back as a finding rather than an exception, because a row can break
 * several rules and reporting only the first would mean fixing a column three times to discover
 * three problems. Severity is the profile's own: an ERROR rule fails the row, a WARNING is worth
 * reading and does not stop anything.</p>
 *
 * <p>Two of §13's rule types - UNIQUE and FOREIGN KEY - assert something about the destination
 * rather than about the value, so they need a query per row. Those are handled by the caller, which
 * owns the destination connection; this class reports them as unchecked rather than pretending.</p>
 */
@Component
@RequiredArgsConstructor
public class RowValidator {

    /** One rule that the value did not satisfy. */
    public record Finding(MigrationErrorCategory category, IssueSeverity severity, String message,
                          Object offendingValue) {
    }

    private final TypeCompatibility typeCompatibility;

    /** Every rule this column breaks, in the order the rules are declared. */
    public List<Finding> validate(Object value, ColumnMappingRes mapping) {
        List<Finding> findings = new ArrayList<>();
        for (ValidationRuleRes rule : mapping.getValidations() == null
                ? List.<ValidationRuleRes>of() : mapping.getValidations()) {
            if (!rule.isEnabled()) {
                continue;
            }
            String failure = check(value, rule, mapping);
            if (failure != null) {
                findings.add(new Finding(categoryOf(rule.getRuleType()), severityOf(rule),
                        rule.getMessage() == null || rule.getMessage().isBlank()
                                ? failure : rule.getMessage(),
                        value));
            }
        }
        return findings;
    }

    /**
     * The destination's own not-null constraint, which is not one of §13's rules and is worth more
     * than all of them: a null landing in a NOT NULL column fails the row at the database, and
     * finding that during a dry run rather than mid-run is the entire point of the exercise.
     */
    public Finding checkNotNull(Object value, ColumnMappingRes mapping) {
        if (value != null || mapping.isDestinationNullable()) {
            return null;
        }
        // A generated or default-carrying key is not the profile's job to fill.
        if (mapping.isDestinationPrimaryKey()) {
            return null;
        }
        return new Finding(MigrationErrorCategory.CONSTRAINT, IssueSeverity.BLOCKER,
                mapping.getDestinationColumn() + " will not accept a null.", null);
    }

    /** Returns the message when the rule is broken, or null when it is satisfied. */
    private String check(Object value, ValidationRuleRes rule, ColumnMappingRes mapping) {
        ValidationRuleType type = rule.getRuleType();

        if (type == ValidationRuleType.REQUIRED) {
            return isEmpty(value) ? "A value is required." : null;
        }
        // Every other rule is about the shape of a value, and a missing value has no shape. Firing
        // them all on a null would report one absent value as six problems and bury the one rule
        // that actually says it may not be absent.
        if (isEmpty(value)) {
            return null;
        }
        String text = String.valueOf(value);

        return switch (type) {
            case MAX_LENGTH -> lengthOver(text, rule.getMaxValue())
                    ? "Longer than " + rule.getMaxValue() + " characters (" + text.length() + ")."
                    : null;
            case MIN_LENGTH -> lengthUnder(text, rule.getMinValue())
                    ? "Shorter than " + rule.getMinValue() + " characters (" + text.length() + ")."
                    : null;
            case DATA_TYPE -> matchesDestinationType(value, mapping)
                    ? null
                    : "Not a valid " + mapping.getDestinationDataType() + ".";
            case NUMERIC -> numeric(text, rule);
            case DATE -> date(text, rule);
            case PATTERN -> matches(text, rule.getPattern());
            case RANGE -> range(text, rule);
            case IN_LIST -> inList(text, rule.getPattern());
            // Both need the destination; the dry run runs them separately where it has one.
            // REQUIRED is answered above, before the null guard - it is the one rule about absence.
            case UNIQUE, FOREIGN_KEY, REQUIRED -> null;
        };
    }

    /** True for the rules that can only be answered by querying the destination. */
    public boolean readsDestination(ValidationRuleType type) {
        return type.readsDestination();
    }

    // --- individual rules ----------------------------------------------------------------------

    private String numeric(String text, ValidationRuleRes rule) {
        BigDecimal number = toNumber(text);
        if (number == null) {
            return "Not a number.";
        }
        return boundsMessage(number, rule);
    }

    private String range(String text, ValidationRuleRes rule) {
        BigDecimal number = toNumber(text);
        if (number == null) {
            // A range over text is a legitimate thing to want (codes between A100 and A999), so it
            // falls back to comparing as text rather than declaring the value invalid.
            return textRange(text, rule);
        }
        return boundsMessage(number, rule);
    }

    private String boundsMessage(BigDecimal number, ValidationRuleRes rule) {
        BigDecimal min = toNumber(rule.getMinValue());
        BigDecimal max = toNumber(rule.getMaxValue());
        if (min != null && number.compareTo(min) < 0) {
            return "Below the minimum of " + rule.getMinValue() + ".";
        }
        if (max != null && number.compareTo(max) > 0) {
            return "Above the maximum of " + rule.getMaxValue() + ".";
        }
        return null;
    }

    private String textRange(String text, ValidationRuleRes rule) {
        if (notBlank(rule.getMinValue()) && text.compareTo(rule.getMinValue()) < 0) {
            return "Sorts before " + rule.getMinValue() + ".";
        }
        if (notBlank(rule.getMaxValue()) && text.compareTo(rule.getMaxValue()) > 0) {
            return "Sorts after " + rule.getMaxValue() + ".";
        }
        return null;
    }

    private String date(String text, ValidationRuleRes rule) {
        return isDate(text, rule.getPattern()) ? null
                : notBlank(rule.getPattern())
                        ? "Not a date in the format " + rule.getPattern() + "."
                        : "Not a date.";
    }

    /** True when the text parses as a date, with the given format or in one of the two ISO shapes. */
    private boolean isDate(String text, String format) {
        try {
            if (notBlank(format)) {
                DateTimeFormatter formatter = DateTimeFormatter.ofPattern(format.strip());
                try {
                    LocalDateTime.parse(text.strip(), formatter);
                } catch (RuntimeException e) {
                    LocalDate.parse(text.strip(), formatter);
                }
                return true;
            }
            String trimmed = text.strip();
            if (trimmed.length() > 10) {
                LocalDateTime.parse(trimmed.replace(' ', 'T'));
            } else {
                LocalDate.parse(trimmed);
            }
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private String matches(String text, String pattern) {
        try {
            return Pattern.compile(pattern).matcher(text).find()
                    ? null
                    : "Does not match " + pattern + ".";
        } catch (PatternSyntaxException e) {
            // The rule itself is broken. Reported against the value because that is where it was
            // discovered, and silently passing a rule nobody can evaluate would be worse.
            return "The rule's pattern is not a valid regular expression.";
        }
    }

    private String inList(String text, String list) {
        Set<String> allowed = Arrays.stream(list.split(","))
                .map(String::strip)
                .filter(part -> !part.isEmpty())
                .collect(Collectors.toSet());
        return allowed.contains(text.strip()) ? null
                : "Not one of " + String.join(", ", allowed) + ".";
    }

    /**
     * §13 "Data type" - whether the value could actually land in the destination column.
     *
     * <p>A value that is already typed has been produced by a parsing transformation and is taken
     * at its word; only text is tested, which is the case this rule exists for.</p>
     */
    private boolean matchesDestinationType(Object value, ColumnMappingRes mapping) {
        if (!(value instanceof String text)) {
            return true;
        }
        String type = mapping.getDestinationDataType();
        if (type == null) {
            return true;
        }
        String family = type.toLowerCase(Locale.ROOT);
        if (family.contains("int") || family.contains("serial")) {
            return toNumber(text) != null && toNumber(text).stripTrailingZeros().scale() <= 0;
        }
        if (family.contains("numeric") || family.contains("decimal") || family.contains("real")
                || family.contains("double") || family.contains("float")) {
            return toNumber(text) != null;
        }
        if (family.contains("bool")) {
            return Set.of("true", "false", "t", "f", "yes", "no", "y", "n", "1", "0")
                    .contains(text.strip().toLowerCase(Locale.ROOT));
        }
        if (family.contains("uuid")) {
            return text.strip().matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}"
                    + "-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
        }
        if (family.contains("date") || family.contains("timestamp")) {
            return isDate(text, null);
        }
        // Text, json, and anything the compatibility table does not recognise: Postgres accepts
        // far more than a name comparison predicts, and guessing here would fail valid rows.
        return typeCompatibility.isCompatible("text", type);
    }

    // --- helpers -------------------------------------------------------------------------------

    private MigrationErrorCategory categoryOf(ValidationRuleType type) {
        return switch (type) {
            case DATA_TYPE -> MigrationErrorCategory.TYPE;
            case UNIQUE, FOREIGN_KEY -> MigrationErrorCategory.CONSTRAINT;
            default -> MigrationErrorCategory.VALIDATION;
        };
    }

    private IssueSeverity severityOf(ValidationRuleRes rule) {
        return rule.getSeverity() == RuleSeverity.WARNING
                ? IssueSeverity.WARNING : IssueSeverity.BLOCKER;
    }

    /** Blank counts as empty: a required column filled with spaces is not filled. */
    private boolean isEmpty(Object value) {
        return value == null || (value instanceof String text && text.isBlank());
    }

    private boolean lengthOver(String text, String max) {
        Integer limit = toInteger(max);
        return limit != null && text.length() > limit;
    }

    private boolean lengthUnder(String text, String min) {
        Integer limit = toInteger(min);
        return limit != null && text.length() < limit;
    }

    private BigDecimal toNumber(String value) {
        if (!notBlank(value)) {
            return null;
        }
        try {
            return new BigDecimal(value.strip());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Integer toInteger(String value) {
        BigDecimal number = toNumber(value);
        return number == null ? null : number.intValue();
    }

    private boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
