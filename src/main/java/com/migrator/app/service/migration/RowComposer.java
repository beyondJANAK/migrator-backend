package com.migrator.app.service.migration;

import com.migrator.app.dto.res.profile.ColumnMappingRes;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns one source row into the values that would be written (Project_Requirement.md §9, §11, §12).
 *
 * <p>The order is fixed and is the same everywhere it matters: <b>read, resolve, transform, default,
 * validate</b>. Reading is what the mapping type decides - a copy, a constant, a merge, a part of a
 * split, an expression, or a foreign key resolved elsewhere. Only then do the transformations run,
 * and only then is a default substituted for a null, because a default applied before the pipeline
 * would be transformed as though it had come from the source.</p>
 *
 * <p>One class for the dry run, the preview and - in slice 8 - the engine. That is the point: a
 * preview computed by different code from the run it is previewing is a preview of nothing.</p>
 */
@Component
@RequiredArgsConstructor
public class RowComposer {

    private final RowTransformer transformer;

    /** One destination column's value, and how it got there. */
    public record ComposedValue(String destinationColumn, Object before, Object after,
                                MigrationErrorCategory errorCategory, String error) {

        public boolean failed() {
            return error != null;
        }
    }

    /**
     * Every included column mapping applied to one source row.
     *
     * @param lookups resolves a foreign key for a LOOKUP mapping. Given the mapping and the raw
     *                source value, it returns the key to write - or throws
     *                {@link RowValueException}. Handed in rather than depended on so the dry run
     *                can resolve against a live destination and a preview can decline to.
     */
    public List<ComposedValue> compose(Map<String, Object> row, List<ColumnMappingRes> mappings,
                                       LookupResolution lookups) {
        List<ComposedValue> values = new ArrayList<>(mappings.size());
        for (ColumnMappingRes mapping : mappings) {
            if (!mapping.isIncluded()) {
                continue;
            }
            values.add(composeOne(row, mapping, lookups));
        }
        return values;
    }

    /** How a LOOKUP column gets its value. */
    @FunctionalInterface
    public interface LookupResolution {
        Object resolve(ColumnMappingRes mapping, Object sourceValue);
    }

    private ComposedValue composeOne(Map<String, Object> row, ColumnMappingRes mapping,
                                     LookupResolution lookups) {
        Object before = null;
        try {
            before = read(row, mapping);
            Object value = before;

            if (mapping.getMappingType() == com.migrator.app.enums.profile.ColumnMappingType.LOOKUP) {
                // Resolution happens before the transformations, because what is transformed is the
                // key that will be written, not the business value that found it.
                value = lookups.resolve(mapping, value);
            }
            value = transformer.apply(value, mapping.getTransformations(), row);

            // §9 "Null handling", in the order the two settings are described in: blank becomes
            // null only if the mapping says so, and the default then fills a null - which is what
            // makes the two of them together mean "an empty string gets the default".
            if (mapping.isBlankAsNull() && value instanceof String text && text.isBlank()) {
                value = null;
            }
            if (value == null && mapping.getDefaultValue() != null) {
                value = mapping.getDefaultValue();
            }
            return new ComposedValue(mapping.getDestinationColumn(), before, value, null, null);
        } catch (RowValueException e) {
            return new ComposedValue(mapping.getDestinationColumn(), before, null,
                    e.getCategory(), e.getMessage());
        } catch (RuntimeException e) {
            // Anything unforeseen is still one row's problem, not the run's. Swallowing it into a
            // failed value keeps a dry run over a million rows from ending at the first surprise.
            return new ComposedValue(mapping.getDestinationColumn(), before, null,
                    MigrationErrorCategory.TRANSFORM,
                    e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
    }

    /** The raw value, before anything is done to it - whatever the mapping type says that means. */
    private Object read(Map<String, Object> row, ColumnMappingRes mapping) {
        return switch (mapping.getMappingType()) {
            case CONSTANT -> mapping.getConstantValue();
            case DIRECT, LOOKUP -> valueOf(row, mapping.getSourceColumn());
            case SPLIT -> split(row, mapping);
            case MERGE -> merge(row, mapping);
            // An expression mapping reads the row rather than a column, so there is nothing to
            // read first - the expression itself is the read.
            case EXPRESSION -> transformer.apply(null,
                    List.of(expressionStep(mapping.getExpression())), row);
        };
    }

    private Object split(Map<String, Object> row, ColumnMappingRes mapping) {
        Object raw = valueOf(row, mapping.getSourceColumn());
        if (raw == null) {
            return null;
        }
        String separator = mapping.getSeparator();
        if (separator == null || separator.isEmpty()) {
            throw new RowValueException(MigrationErrorCategory.TRANSFORM,
                    "This column is split from " + mapping.getSourceColumn()
                            + " but no delimiter is set.", raw);
        }
        String[] parts = transformer.asText(raw).split(java.util.regex.Pattern.quote(separator), -1);
        int index = mapping.getSplitIndex() == null ? 0 : mapping.getSplitIndex();
        // A part that is not there is null rather than a failure: "Ada" split on a space has no
        // second part, and a person with one name is data, not an error.
        return index >= 0 && index < parts.length ? parts[index] : null;
    }

    private Object merge(Map<String, Object> row, ColumnMappingRes mapping) {
        List<String> columns = splitCsv(mapping.getSourceColumns());
        String separator = mapping.getSeparator() == null ? "" : mapping.getSeparator();
        List<String> parts = new ArrayList<>(columns.size());
        for (String column : columns) {
            Object value = valueOf(row, column);
            // A null part contributes nothing rather than the word "null", and is skipped rather
            // than emptied so "Ada Lovelace" does not become "Ada  Lovelace" for a missing middle.
            if (value != null) {
                String text = transformer.asText(value);
                if (!text.isBlank()) {
                    parts.add(text);
                }
            }
        }
        return parts.isEmpty() ? null : String.join(separator, parts);
    }

    /**
     * A column's value, matched case-insensitively and accepting an {@code alias.column} name.
     *
     * <p>The alias form is what a joined source (docs/RELATIONSHIPS.md §5) produces, and the case
     * insensitivity is because PostgreSQL folds unquoted identifiers to lower case while the
     * profile stores whatever the user typed.</p>
     */
    private Object valueOf(Map<String, Object> row, String column) {
        if (column == null) {
            return null;
        }
        if (row.containsKey(column)) {
            return row.get(column);
        }
        String wanted = column.toLowerCase(java.util.Locale.ROOT);
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(wanted)) {
                return entry.getValue();
            }
        }
        // A qualified name whose alias the reader flattened away - the column is still there under
        // its bare name, and the profile's alias is how the user refers to it.
        int dot = column.indexOf('.');
        if (dot > 0) {
            return valueOf(row, column.substring(dot + 1));
        }
        throw new RowValueException(MigrationErrorCategory.SCHEMA,
                "The source row has no column called " + column + ".");
    }

    /** A source row as a plain, order-preserving map - what everything above expects. */
    public Map<String, Object> toRow(Map<String, Object> raw) {
        return new LinkedHashMap<>(raw);
    }

    private com.migrator.app.dto.res.profile.TransformationRes expressionStep(String expression) {
        return com.migrator.app.dto.res.profile.TransformationRes.builder()
                .transformationType(com.migrator.app.enums.profile.TransformationType.CUSTOM_EXPRESSION)
                .expression(expression)
                .enabled(true)
                .build();
    }

    private List<String> splitCsv(String value) {
        if (value == null) {
            return List.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::strip)
                .filter(part -> !part.isEmpty())
                .toList();
    }
}
