package com.migrator.app.service.migration;

import com.migrator.app.dto.res.profile.ColumnMappingRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.enums.profile.WriteMode;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import com.migrator.app.enums.profile.ResolveVia;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One source row, all the way to the destination: composed, validated, written, recorded.
 *
 * <p>Extracted from {@link MigrationOrchestrator} when slice 9 arrived, and the extraction is the
 * point rather than tidiness. A retry has to reproduce <em>exactly</em> what the first attempt did -
 * the same transformations, the same validation, the same insert, the same identity-map bookkeeping.
 * Written twice it would be right twice on the day and would drift the first time either side is
 * changed, and the symptom of that drift is a retry that reports success while writing a row the
 * engine would have rejected. There is one copy, and both callers use it.</p>
 *
 * <p>Stateless. Everything that has a lifetime - the prepared insert, the identity map, the lookup
 * caches - is passed in as a session the caller opens and closes, so this class can be a singleton
 * shared by the engine thread and a retry running on a request thread at the same time.</p>
 */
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

    /**
     * Composes and writes one row.
     *
     * <p>Never throws for a bad row. Every failure a row can cause - a value that will not transform,
     * a validation rule it breaks, a foreign key that resolves to nothing, a constraint the
     * destination rejects it on - comes back as a {@code FAILED} outcome, because a migration that
     * stopped at the first bad row would be unusable on real data. What it does <em>not</em> catch is
     * a failure of the table itself; those are the caller's to handle, and they end the table rather
     * than one row.</p>
     */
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

                // §19 idempotency. An entity already written is not written twice, which is what
                // makes a resume safe to overlap the batch it was interrupted in - and what stops a
                // retry from double-inserting a record whose first attempt actually succeeded and
                // then failed on something afterwards.
                if (identityMap.find(entity, businessKeyHash).isPresent()) {
                    return skipped(values);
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

    /**
     * A foreign key, from whichever of the two mechanisms the rule names.
     *
     * <p>Public because the engine's deferred second pass composes rows without going through
     * {@link #write}, and must resolve foreign keys exactly the same way when it does.</p>
     *
     * <p>{@code IDENTITY_MAP} is the one a dry run cannot answer, because it reads keys the run
     * assigns as it goes. Here it can: the parent table was written first, because the ordering put
     * it there. On a retry it is answerable for a different reason - the run has finished, so every
     * key it ever wrote is in the map already.</p>
     */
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
        if (action == com.migrator.app.enums.profile.LookupMissingAction.LEAVE_NULL) return null;
        if (action == com.migrator.app.enums.profile.LookupMissingAction.USE_DEFAULT) return column.getLookup().getDefaultValue();
        return found.orElseThrow(() -> new RowValueException(
                MigrationErrorCategory.RELATIONSHIP,
                "No " + entity + " with key \"" + sourceValue + "\" was written by this run.",
                sourceValue));
    }

    /**
     * The values of a table's business key, in the order the key declares them.
     *
     * <p>The case-insensitive second look matters more than it appears: business keys are typed by a
     * person into the profile, while column names come back from the catalogue in whatever case the
     * database stores them. Matching only exactly would turn a capitalisation difference into every
     * row of the table failing to find its own key.</p>
     */
    public List<String> businessKeyValues(Map<String, Object> row, String businessKey) {
        List<String> values = new java.util.ArrayList<>();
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

    /**
     * Whether a row written by this mapping can be safely deleted again (slice 16).
     *
     * <p>Only the insert-only modes. {@code UPDATE} matches a row that already existed, and
     * {@code UPSERT}'s {@code on conflict do update} returns a key whether it inserted or matched -
     * so for both of them a recorded key is not evidence that this run created the row, and a
     * rollback acting on one would destroy data the migration never wrote.</p>
     */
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
