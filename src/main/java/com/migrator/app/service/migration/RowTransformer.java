package com.migrator.app.service.migration;

import com.migrator.app.dto.res.profile.TransformationRes;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import com.migrator.app.enums.profile.TransformationType;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.SimpleEvaluationContext;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs a column's transformation pipeline over one value (Project_Requirement.md §12).
 *
 * <p>Each step takes what the previous one produced, which is the whole reason the pipeline is a
 * list and not a set of flags - trim then parse-as-date is a different thing from parse-as-date
 * then trim, and only one of them works. A step that fails throws rather than returning null,
 * because "the date did not parse" and "the date was null" are different outcomes and a migration
 * that conflates them writes nulls where it should have reported failures.</p>
 *
 * <p>Most steps work on the value's text rendering; the three parsing steps return a typed value,
 * which is what lets a text source land in a real {@code date} or {@code numeric} column. A parsing
 * step is therefore usually last, and a step after one is applied to its text form again.</p>
 *
 * <p>This is the dry run's transformer and it will be the engine's. One implementation, so a
 * preview cannot promise something the run does not do.</p>
 */
@Component
public class RowTransformer {

    private static final ExpressionParser PARSER = new SpelExpressionParser();

    /**
     * Parsed expressions, keyed by their text. A pipeline runs per row, and re-parsing the same
     * expression a million times would cost more than everything else here put together.
     */
    private final Map<String, Expression> expressions = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>(128, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String,Expression> entry) { return size() > 1000; }
    });

    private static final Set<String> DEFAULT_TRUE_VALUES =
            Set.of("true", "t", "yes", "y", "1", "on");

    /**
     * Applies every enabled step in order.
     *
     * @param row the whole source row, for a custom expression that reads more than its own column
     */
    public Object apply(Object value, List<TransformationRes> steps, Map<String, Object> row) {
        Object current = value;
        for (TransformationRes step : steps == null ? List.<TransformationRes>of() : steps) {
            if (!step.isEnabled()) {
                continue;
            }
            current = applyStep(current, step, row);
        }
        return current;
    }

    private Object applyStep(Object value, TransformationRes step, Map<String, Object> row) {
        TransformationType type = step.getTransformationType();

        // A custom expression is the one step that is handed the null, because deciding what a
        // missing value becomes is exactly the kind of thing it exists for.
        if (type == TransformationType.CUSTOM_EXPRESSION) {
            return evaluate(step.getExpression(), value, row);
        }
        // Everything else has nothing to do to a null. Uppercasing nothing is nothing, and a
        // parsing step given nothing produces nothing rather than failing - a null source value is
        // not a data-quality problem, and §13's REQUIRED rule is where that decision belongs.
        if (value == null) {
            return null;
        }
        String text = asText(value);

        return switch (type) {
            case TRIM -> text.strip();
            case UPPERCASE -> text.toUpperCase(Locale.ROOT);
            case LOWERCASE -> text.toLowerCase(Locale.ROOT);
            case TITLE_CASE -> titleCase(text);
            case PREFIX -> orEmpty(step.getPattern()) + text;
            case SUFFIX -> text + orEmpty(step.getPattern());
            case REPLACE -> text.replace(orEmpty(step.getPattern()), orEmpty(step.getReplacement()));
            case REGEX_REPLACE -> regexReplace(text, step);
            case SUBSTRING -> substring(text, step);
            case FORMAT -> orEmpty(step.getPattern()).replace("{value}", text);
            case TO_DATE -> toDate(text, step);
            case TO_NUMBER -> toNumber(text, step);
            case TO_BOOLEAN -> toBoolean(text, step);
            case CUSTOM_EXPRESSION -> value;
        };
    }

    // --- the steps that can fail ---------------------------------------------------------------

    private String regexReplace(String text, TransformationRes step) {
        try {
            return text.replaceAll(orEmpty(step.getPattern()), orEmpty(step.getReplacement()));
        } catch (RuntimeException e) {
            // A bad pattern is a configuration error, not a data one, but it can only be found by
            // running it - so it is reported as the transform failure it is, with the pattern.
            throw new RowValueException(MigrationErrorCategory.TRANSFORM,
                    "The pattern \"" + step.getPattern() + "\" is not a valid regular expression: "
                            + e.getMessage(), text);
        }
    }

    /**
     * Out-of-range is clamped rather than refused: a substring of the first ten characters over a
     * six-character value obviously means "as much as there is", and failing the row instead would
     * make the step unusable on any column of varying length - which is all of them.
     */
    private String substring(String text, TransformationRes step) {
        int start = wholeNumber(step.getPattern(), "start position");
        int length = wholeNumber(step.getReplacement(), "length");
        if (start < 0 || length < 0) {
            throw new RowValueException(MigrationErrorCategory.TRANSFORM,
                    "A substring cannot start at or run for a negative number of characters.", text);
        }
        if (start >= text.length()) {
            return "";
        }
        return text.substring(start, Math.min(start + length, text.length()));
    }

    /**
     * §12 "Date format conversion". With no output format the result is a real date value, which is
     * what a {@code date} or {@code timestamp} destination column wants; with one it is text in
     * that shape, for a destination that stores dates as strings.
     */
    private Object toDate(String text, TransformationRes step) {
        String input = orEmpty(step.getPattern()).strip();
        String output = orEmpty(step.getReplacement()).strip();
        String trimmed = text.strip();

        try {
            if (input.isEmpty()) {
                // No input format given, so the value has to already be in one of the two shapes
                // every database and every export agrees on.
                LocalDateTime parsed = trimmed.length() > 10
                        ? LocalDateTime.parse(trimmed.replace(' ', 'T'))
                        : LocalDate.parse(trimmed).atStartOfDay();
                return output.isEmpty() ? parsed : DateTimeFormatter.ofPattern(output).format(parsed);
            }
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern(input);
            // A pattern with no time fields cannot produce a LocalDateTime, and which it is cannot
            // be known without trying - so the date-only reading is the fallback rather than a
            // guess made by inspecting the pattern.
            LocalDateTime parsed;
            try {
                parsed = LocalDateTime.parse(trimmed, formatter);
            } catch (DateTimeParseException e) {
                parsed = LocalDate.parse(trimmed, formatter).atStartOfDay();
            }
            return output.isEmpty() ? parsed : DateTimeFormatter.ofPattern(output).format(parsed);
        } catch (DateTimeParseException e) {
            throw new RowValueException(MigrationErrorCategory.TRANSFORM,
                    input.isEmpty()
                            ? "\"" + trimmed + "\" is not a date. Give the format the source uses."
                            : "\"" + trimmed + "\" does not match the format " + input + ".",
                    text);
        } catch (IllegalArgumentException e) {
            throw new RowValueException(MigrationErrorCategory.TRANSFORM,
                    "\"" + (input.isEmpty() ? output : input) + "\" is not a valid date format.", text);
        }
    }

    /**
     * §12 "Number formatting". Grouping separators, currency symbols and spaces are stripped, since
     * every one of them is ordinary in an exported number and none of them is part of the value.
     *
     * <p>What is deliberately <b>not</b> done is guessing which of {@code .} and {@code ,} is the
     * decimal point. {@code 1,234} is one thousand two hundred and thirty-four in one locale and
     * one-and-a-bit in another, and a migration that decides that by inspecting the string will be
     * right until the row where it is not. The comma is treated as grouping, which is the SQL and
     * export convention; a source that uses it the other way needs a Replace step first, and the
     * platform review's locale-explicit cleaning in slice 8 is the proper fix.</p>
     */
    private Object toNumber(String text, TransformationRes step) {
        String cleaned = text.strip().replaceAll("[\\s,\\u00A0]", "").replaceAll("^[^0-9+\\-.]+", "");
        if (cleaned.isEmpty()) {
            throw new RowValueException(MigrationErrorCategory.TRANSFORM,
                    "\"" + text + "\" holds no number.", text);
        }
        try {
            BigDecimal number = new BigDecimal(cleaned);
            String decimals = orEmpty(step.getPattern()).strip();
            if (decimals.isEmpty()) {
                return number;
            }
            return number.setScale(wholeNumber(decimals, "decimal places"), RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            throw new RowValueException(MigrationErrorCategory.TRANSFORM,
                    "\"" + text + "\" is not a number.", text);
        }
    }

    /**
     * §12 "Boolean conversion". Anything not in the true list is false rather than a failure -
     * a boolean column has two values and there is nowhere for a third answer to go.
     */
    private Object toBoolean(String text, TransformationRes step) {
        String configured = orEmpty(step.getPattern()).strip();
        Set<String> trueValues = configured.isEmpty()
                ? DEFAULT_TRUE_VALUES
                : Set.of(configured.toLowerCase(Locale.ROOT).split("\\s*,\\s*"));
        return trueValues.contains(text.strip().toLowerCase(Locale.ROOT));
    }

    /**
     * A custom expression (§12), with {@code #value} as the current value and {@code #row} as the
     * whole source row.
     *
     * <p>Evaluated in a {@link SimpleEvaluationContext}, which is the security decision here and
     * not an incidental one. A full SpEL context resolves {@code T(...)} type references and
     * constructors, so an expression saved in a profile would be arbitrary code running as the
     * application - an escalation from "can configure a migration" to "owns the server", including
     * the key that decrypts every other connection's credentials.</p>
     *
     * <p>{@code withInstanceMethods()} is on because without it {@code #value.toUpperCase()} does
     * not work, and an expression language that cannot call a method is not one anybody would use.
     * It does not reopen the hole: this context blocks {@code getClass()} specifically, which is
     * the route back to {@code Class.forName} that would otherwise make instance methods equivalent
     * to full reflection. Verified rather than assumed - {@code T(java.lang.Runtime)},
     * {@code new java.io.File(...)} and {@code #value.getClass()} are all refused.</p>
     */
    private Object evaluate(String expression, Object value, Map<String, Object> row) {
        if (expression == null || expression.isBlank()) {
            return value;
        }
        try {
            Expression parsed = expressions.computeIfAbsent(expression, PARSER::parseExpression);
            // Built per evaluation because the variables below are per row and a shared context
            // would be a data race between two rows the moment the engine reads in parallel.
            EvaluationContext context = SimpleEvaluationContext.forReadOnlyDataBinding()
                    .withInstanceMethods()
                    .build();
            context.setVariable("value", value);
            context.setVariable("row", row);
            return parsed.getValue(context);
        } catch (RuntimeException e) {
            throw new RowValueException(MigrationErrorCategory.TRANSFORM,
                    "The expression could not be evaluated: " + rootMessage(e), value);
        }
    }

    // --- helpers -------------------------------------------------------------------------------

    /** The rendering every text step works on. Kept in one place so the steps cannot disagree. */
    public String asText(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof byte[] bytes) {
            return "<" + bytes.length + " bytes>";
        }
        return String.valueOf(value);
    }

    private String titleCase(String text) {
        StringBuilder result = new StringBuilder(text.length());
        boolean startOfWord = true;
        for (char character : text.toCharArray()) {
            result.append(startOfWord ? Character.toUpperCase(character)
                    : Character.toLowerCase(character));
            startOfWord = !Character.isLetterOrDigit(character);
        }
        return result.toString();
    }

    private int wholeNumber(String value, String what) {
        try {
            return Integer.parseInt(orEmpty(value).strip());
        } catch (NumberFormatException e) {
            throw new RowValueException(MigrationErrorCategory.TRANSFORM,
                    "The " + what + " has to be a whole number.", value);
        }
    }

    private String orEmpty(String value) {
        return value == null ? "" : value;
    }

    private String rootMessage(RuntimeException e) {
        Throwable cause = e;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage() == null ? e.toString() : cause.getMessage();
    }
}
