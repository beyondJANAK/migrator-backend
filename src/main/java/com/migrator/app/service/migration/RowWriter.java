package com.migrator.app.service.migration;

import com.migrator.app.dto.res.profile.ColumnMappingRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import com.migrator.app.enums.profile.KeyStrategy;
import com.migrator.app.enums.profile.LookupMissingAction;
import com.migrator.app.enums.profile.ResolveVia;
import com.migrator.app.enums.profile.WriteMode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class RowWriter {

    private final RowComposer composer;
    private final RowValidator validator;
    private final IdentityMapService identityMapService;

    public enum Kind {
        /** Written to the destination. */
        WRITTEN,
        /** Deliberately not written: already migrated, or the write mode says skip. */
        SKIPPED,
        /** Rejected. {@link Outcome} carries why, in a category and in words. */
        FAILED
    }

    /**
     * What became of one row.
     *
     * @param transformed the row as it would have been written, kept even on failure - it is what
     *                    makes a failed record explicable without the source database
     */
    public record Outcome(Kind kind, Map<String, Object> transformed, String destinationKey,
                          MigrationErrorCategory errorCategory, String errorMessage,
                          String errorCode) {

        public boolean failed() {
            return kind == Kind.FAILED;
        }

        /** Written or skipped - either way, this row no longer needs migrating. */
        public boolean settled() {
            return kind != Kind.FAILED;
        }
    }

    public Outcome write(Map<String, Object> row, TableMappingRes mapping,
                         List<ColumnMappingRes> columns,
                         DestinationWriter.Session write,
                         IdentityMapService.Session identityMap,
                         LookupResolver.Session lookups) {
        Map<String, Object> values = new LinkedHashMap<>();
        String entity = mapping.getLogicalEntity();
        String businessKeyHash = null;
        String businessKeyText = null;

        try {
            if (entity != null && mapping.getSourceBusinessKey() != null) {
                List<String> keyValues = businessKeyValues(row, mapping.getSourceBusinessKey());
                businessKeyHash = identityMapService.hash(keyValues);
                businessKeyText = identityMapService.text(keyValues);

                // makes a resume safe to overlap the batch it was interrupted in - and what stops a
                // retry from double-inserting a record whose first attempt actually succeeded and
                // then failed on something afterwards.
                if (identityMap.find(entity, businessKeyHash).isPresent()) {
                    return skipped(values);
                }
                // Derived before the row is composed so a mapped column may still override it -
                // a profile that maps the key explicitly has said what it wants there.
                if (mapping.getEffectiveKeyStrategy() == KeyStrategy.DETERMINISTIC_UUID
                        && write.keyColumn() != null) {
                    values.put(write.keyColumn(),
                            identityMapService.deterministicKey(entity, keyValues));
                }
            }

            for (RowComposer.ComposedValue value : composer.compose(row, columns,
                    (column, sourceValue) ->
                            resolveLookup(column, sourceValue, identityMap, lookups))) {
                if (value.failed()) {
                    throw new RowValueException(value.errorCategory(), value.error());
                }
                ColumnMappingRes column = columnFor(columns, value.destinationColumn());
                RowValidator.Finding notNull = validator.checkNotNull(value.after(), column);
                if (notNull != null) {
                    throw new RowValueException(notNull.category(), notNull.message());
                }
                for (RowValidator.Finding finding : validator.validate(value.after(), column)) {
                    if (finding.severity().isBlocker()) {
                        throw new RowValueException(finding.category(), finding.message());
                    }
                }
                values.put(value.destinationColumn(), value.after());
            }

            DestinationWriter.Written written = write.write(values);
            if (written.skipped()) {
                return skipped(values);
            }
            if (entity != null && businessKeyHash != null && written.destinationKey() != null) {
                identityMap.record(entity, businessKeyHash, businessKeyText,
                        mapping.getDestinationTable(), written.destinationKey(),
                        written.destinationKeyType());
            } else if (written.destinationKey() != null && rollbackable(mapping)) {
                // Roadmap slice 16. A mapping with no logical entity used to record nothing, which
                // left the rows it wrote impossible to find again and made every ordinary
                // table-to-table migration permanently un-undoable. This records the key so a run
                // can be rolled back whether or not somebody configured cross-table identity for an
                // unrelated reason.
                //
                // Insert-only modes only, and that restriction is the whole safety of it: UPDATE and
                // UPSERT both return the key of a row that may have been there already, so recording
                // one here would tell a rollback to delete a row this migration never created.
                identityMap.recordUntracked(mapping.getDestinationTable(),
                        written.destinationKey(), written.destinationKeyType());
            }
            return new Outcome(Kind.WRITTEN, values, written.destinationKey(), null, null, null);
        } catch (RowValueException e) {
            return new Outcome(Kind.FAILED, values, null, e.getCategory(), e.getMessage(),
                    e.getErrorCode());
        } catch (RuntimeException e) {
            // Anything the destination itself threw that the writer did not already classify. It is
            // a constraint far more often than not, and a wrong category on a row that genuinely
            // failed is a much smaller problem than an exception escaping into the run loop.
            return new Outcome(Kind.FAILED, values, null, MigrationErrorCategory.CONSTRAINT,
                    rootMessage(e), null);
        }
    }

    public Object resolveLookup(ColumnMappingRes column, Object sourceValue,
                                IdentityMapService.Session identityMap,
                                LookupResolver.Session lookups) {
        if (column.getLookup() == null
                || column.getLookup().getResolveVia() != ResolveVia.IDENTITY_MAP) {
            return lookups.resolve(column, sourceValue);
        }
        if (sourceValue == null) {
            return null;
        }
        String entity = column.getLookup().getSourceEntity();
        String hash = identityMapService.hash(List.of(String.valueOf(sourceValue)));
        var found = identityMap.find(entity, hash);
        if (found.isPresent()) return found.get();
        var action = column.getLookup().getOnMissing();
        if (action == LookupMissingAction.LEAVE_NULL) return null;
        if (action == LookupMissingAction.USE_DEFAULT) return column.getLookup().getDefaultValue();
        return found.orElseThrow(() -> new RowValueException(
                MigrationErrorCategory.RELATIONSHIP,
                "No " + entity + " with key \"" + sourceValue + "\" was written by this run.",
                sourceValue));
    }

    public List<String> businessKeyValues(Map<String, Object> row, String businessKey) {
        List<String> values = new ArrayList<>();
        for (String column : businessKey.split(",")) {
            String name = column.strip();
            Object value = row.get(name);
            if (value == null) {
                value = row.entrySet().stream()
                        .filter(entry -> entry.getKey().equalsIgnoreCase(name))
                        .findFirst()
                        .map(Map.Entry::getValue)
                        .orElse(null);
            }
            values.add(value == null ? null : String.valueOf(value));
        }
        return values;
    }

    private Outcome skipped(Map<String, Object> values) {
        return new Outcome(Kind.SKIPPED, values, null, null, null, null);
    }

    private boolean rollbackable(TableMappingRes mapping) {
        WriteMode mode = mapping.getWriteMode();
        return mode != null && !mode.requiresKeyColumns();
    }

    private ColumnMappingRes columnFor(List<ColumnMappingRes> columns, String destinationColumn) {
        return columns.stream()
                .filter(column -> column.getDestinationColumn().equals(destinationColumn))
                .findFirst()
                .orElseThrow();
    }

    private String rootMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        String message = cause.getMessage();
        return message == null ? cause.getClass().getSimpleName() : message;
    }
}
