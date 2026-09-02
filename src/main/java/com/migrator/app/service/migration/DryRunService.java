package com.migrator.app.service.migration;

import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.dto.req.migration.DryRunReq;
import com.migrator.app.dto.req.migration.MappingPreviewReq;
import com.migrator.app.dto.res.migration.DryRunIssueRes;
import com.migrator.app.dto.res.migration.DryRunRes;
import com.migrator.app.dto.res.migration.DryRunTableRes;
import com.migrator.app.dto.res.migration.MappingPreviewRes;
import com.migrator.app.dto.res.migration.PreviewRowRes;
import com.migrator.app.dto.res.migration.PreviewValueRes;
import com.migrator.app.dto.res.profile.ColumnMappingRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.enums.migration.IssueSeverity;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import com.migrator.app.service.profile.MappingService;
import com.migrator.app.service.access.ProjectAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A migration that reads everything and writes nothing (Project_Requirement.md §14).
 *
 * <p>Preflight first, always. When it does not pass there is no dry run: reading a million rows
 * against a mapping whose destination column no longer exists would spend real time proving
 * something already known, and every row would report the same problem.</p>
 *
 * <p>Then, per table, a bounded sample is read and put through the same {@link RowComposer},
 * {@link RowTransformer} and {@link RowValidator} the engine will use in slice 8. That sharing is
 * the whole design: a dry run computed by different code from the run it predicts is a prediction
 * of nothing. What it cannot answer is what only writing can - a unique index the destination will
 * refuse, a key the run has not assigned yet - and it says so rather than guessing.</p>
 *
 * <p>Nothing is persisted. A dry run is a question about a profile as it stands, and its answer
 * stops being true the moment either schema changes; a stored copy would look authoritative and
 * quietly go stale. Runs that really happened are slice 8's, and their history is slice 10's.</p>
 */
@Service
@RequiredArgsConstructor
public class DryRunService {

    /** Beyond this many distinct problems the report is noise, and the count is the message. */
    private static final int MAX_ISSUES_PER_TABLE = 25;
    private static final int MAX_ISSUES_OVERALL = 40;
    private static final int SAMPLE_VALUE_LENGTH = 120;

    private final PreflightService preflightService;
    private final ProjectAccess projectAccess;
    private final MappingService mappingService;
    private final SourceRowReader rowReader;
    private final RowComposer composer;
    private final RowValidator validator;
    private final LookupResolver lookupResolver;
    private final String className = this.getClass().getName();

    public DryRunRes run(Long projectId, Long profileId, DryRunReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        long startedAt = System.currentTimeMillis();

        PreflightService.Resolved resolved = preflightService.resolve(projectId, profileId);
        DryRunRes.DryRunResBuilder result = DryRunRes.builder()
                .profileId(resolved.profile().getId())
                .profileName(resolved.profile().getName())
                .profileVersion(resolved.profile().getVersion())
                .ranAt(LocalDateTime.now())
                .preflight(resolved.preflight())
                .sampleSize(req.getSampleSize())
                .tables(List.of())
                .issues(List.of());

        if (!resolved.canProceed()) {
            return result.elapsedMs(System.currentTimeMillis() - startedAt).build();
        }

        LookupResolver.Session lookups = lookupResolver.open(resolved.destination());
        List<DryRunTableRes> tables = new ArrayList<>();
        IssueTally overall = new IssueTally();
        long sampled = 0;
        long valid = 0;
        long invalid = 0;
        long warned = 0;
        long estimatedTotal = 0;

        for (TableMappingRes table : inRunOrder(resolved)) {
            DryRunTableRes outcome = runTable(resolved, table, lookups, req.getSampleSize(), overall);
            tables.add(outcome);
            sampled += outcome.getSampledRows();
            valid += outcome.getValidRows();
            invalid += outcome.getInvalidRows();
            warned += outcome.getWarningRows();
            estimatedTotal += outcome.getEstimatedRows();
        }

        // Reported once at the end rather than per row: "these 4,000 rows reference a customer this
        // run has not written yet" is a fact about the design, not four thousand problems.
        lookups.deferredEntities().forEach((entity, rows) -> overall.add(
                MigrationErrorCategory.RELATIONSHIP, IssueSeverity.WARNING, null,
                "Keys for " + entity + " are assigned during the run, so these references can only "
                        + "be checked by running it.", null, rows));

        long elapsed = System.currentTimeMillis() - startedAt;
        return result
                .tables(tables)
                .sampledRows(sampled)
                .validRows(valid)
                .invalidRows(invalid)
                .warningRows(warned)
                .estimatedTotalRows(estimatedTotal)
                .estimatedTotalMs(extrapolate(elapsed, sampled, estimatedTotal))
                .issues(overall.top(MAX_ISSUES_OVERALL))
                .elapsedMs(elapsed)
                .build();
    }

    /**
     * §26 - a handful of real rows through one table mapping, before and after.
     *
     * <p>The same composer as the dry run, called with the same arguments. The gap it closes is
     * that the wizard maps columns and never shows what a value becomes; the gap it must not open
     * is a second opinion about that.</p>
     */
    public MappingPreviewRes preview(Long projectId, Long profileId, Long tableMappingId,
                                     MappingPreviewReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        PreflightService.Resolved resolved = preflightService.resolve(projectId, profileId);

        TableMappingRes table = resolved.includedTables().stream()
                .filter(candidate -> candidate.getId().equals(tableMappingId))
                .findFirst()
                .orElseGet(() -> {
                    // Excluded mappings are still worth previewing - that is how someone decides
                    // whether to include one - so the lookup falls back to the full list.
                    return mappingService.listTableMappings(projectId, profileId).stream()
                            .filter(candidate -> candidate.getId().equals(tableMappingId))
                            .findFirst()
                            .orElseThrow(() -> new ResourceNotFoundException("Table mapping not found."));
                });

        List<ColumnMappingRes> columns = includedColumns(resolved, table);
        MappingPreviewRes.MappingPreviewResBuilder preview = MappingPreviewRes.builder()
                .tableMappingId(table.getId())
                .sourceTable(table.getSourceTable())
                .destinationTable(table.getDestinationTable())
                .columns(columns.stream().map(ColumnMappingRes::getDestinationColumn).toList())
                .rows(List.of());

        if (columns.isEmpty()) {
            throw new BadRequestException("Nothing is mapped for " + table.getSourceTable()
                    + " yet, so there is nothing to preview.");
        }
        // Deliberately not gated on preflight passing. A preview is opened from the mapping editor
        // and is most useful while the profile is unfinished - refusing it because some *other*
        // table mapping has no columns yet would withhold the tool exactly when it is wanted. Only
        // this table's own source has to be readable, and the catch below reports it when it is not.
        if (resolved.source() == null) {
            return preview.readError("The source connection has been deleted.").build();
        }

        List<Map<String, Object>> rows;
        try {
            // Preflight stops introspecting once a connection fails, so the columns for this table
            // may not be in the map it handed back - reading them here keeps the preview working
            // on a profile whose other mappings are broken.
            rowReader.ensureColumnsLoaded(resolved.source(), table, resolved.sourceColumns());
            rows = rowReader.read(resolved.source(), table, resolved.sourceColumns(), req.getRows());
        } catch (RuntimeException e) {
            return preview.readError(rootMessage(e)).build();
        }

        LookupResolver.Session lookups = lookupResolver.open(resolved.destination());
        List<PreviewRowRes> previewed = new ArrayList<>(rows.size());
        long invalid = 0;

        for (int index = 0; index < rows.size(); index++) {
            Map<String, Object> row = rows.get(index);
            List<PreviewValueRes> values = new ArrayList<>(columns.size());
            boolean rowValid = true;

            for (RowComposer.ComposedValue value :
                    composer.compose(row, columns, lookups::resolve)) {
                ColumnMappingRes mapping = columnFor(columns, value.destinationColumn());
                String error = value.error();
                MigrationErrorCategory category = value.errorCategory();

                if (error == null) {
                    RowValidator.Finding finding = firstBlocking(value.after(), mapping);
                    if (finding != null) {
                        error = finding.message();
                        category = finding.category();
                    }
                }
                if (error != null) {
                    rowValid = false;
                }
                String before = text(value.before());
                String after = text(value.after());
                values.add(PreviewValueRes.builder()
                        .destinationColumn(value.destinationColumn())
                        .sourceColumn(sourceLabel(mapping))
                        .before(before)
                        .after(after)
                        .changed(before == null ? after != null : !before.equals(after))
                        .errorCategory(category)
                        .error(error)
                        .build());
            }
            if (!rowValid) {
                invalid++;
            }
            previewed.add(PreviewRowRes.builder()
                    .rowNumber(index + 1)
                    .valid(rowValid)
                    .values(values)
                    .build());
        }
        return preview.rows(previewed).invalidRows(invalid).build();
    }

    // --- one table ---------------------------------------------------------------------------

    private DryRunTableRes runTable(PreflightService.Resolved resolved, TableMappingRes table,
                                    LookupResolver.Session lookups, int sampleSize,
                                    IssueTally overall) {
        long startedAt = System.currentTimeMillis();
        IssueTally tally = new IssueTally();
        DryRunTableRes.DryRunTableResBuilder outcome = DryRunTableRes.builder()
                .tableMappingId(table.getId())
                .sourceTable(table.getSourceTable())
                .destinationTable(table.getDestinationTable())
                .runsAt(runPosition(resolved, table))
                .issues(List.of());
        long estimated = rowReader.estimateRows(resolved.source(), table);

        List<ColumnMappingRes> columns = includedColumns(resolved, table);
        List<Map<String, Object>> rows;
        try {
            rows = rowReader.read(resolved.source(), table, resolved.sourceColumns(), sampleSize);
        } catch (RuntimeException e) {
            return outcome.readError(rootMessage(e))
                    .estimatedRows(estimated)
                    .elapsedMs(System.currentTimeMillis() - startedAt)
                    .build();
        }

        // §13 "Duplicate rows" - the source contradicting itself, which is a different problem from
        // colliding with what is already in the destination and is only visible across rows.
        Set<String> seenKeys = new LinkedHashSet<>();
        List<String> duplicateKeyColumns = table.isDetectDuplicateRows()
                ? splitCsv(table.getKeyColumns()) : List.of();

        long valid = 0;
        long invalid = 0;
        long warned = 0;

        for (Map<String, Object> row : rows) {
            boolean rowFailed = false;
            boolean rowWarned = false;

            for (RowComposer.ComposedValue value : composer.compose(row, columns, lookups::resolve)) {
                ColumnMappingRes mapping = columnFor(columns, value.destinationColumn());
                if (value.failed()) {
                    tally.add(value.errorCategory(), IssueSeverity.BLOCKER,
                            value.destinationColumn(), value.error(), value.before(), 1);
                    rowFailed = true;
                    continue;
                }
                RowValidator.Finding notNull = validator.checkNotNull(value.after(), mapping);
                if (notNull != null) {
                    tally.add(notNull.category(), notNull.severity(), value.destinationColumn(),
                            notNull.message(), null, 1);
                    rowFailed = true;
                }
                for (RowValidator.Finding finding : validator.validate(value.after(), mapping)) {
                    tally.add(finding.category(), finding.severity(), value.destinationColumn(),
                            finding.message(), finding.offendingValue(), 1);
                    if (finding.severity().isBlocker()) {
                        rowFailed = true;
                    } else {
                        rowWarned = true;
                    }
                }
            }

            if (!duplicateKeyColumns.isEmpty()) {
                String key = keyOf(row, duplicateKeyColumns);
                if (!seenKeys.add(key)) {
                    tally.add(MigrationErrorCategory.CONSTRAINT, IssueSeverity.BLOCKER, null,
                            "Two source rows share the key " + key + ".", key, 1);
                    rowFailed = true;
                }
            }

            if (rowFailed) {
                invalid++;
            } else {
                valid++;
                if (rowWarned) {
                    warned++;
                }
            }
        }

        tally.copyInto(overall);
        return outcome
                // reltuples is the planner's estimate and is stale until the table is analysed - on
                // one never written to since it was created it reads zero. Reporting fewer rows
                // than were just read would be visibly wrong, so the sample is the floor.
                .estimatedRows(Math.max(estimated, rows.size()))
                .sampledRows(rows.size())
                .validRows(valid)
                .invalidRows(invalid)
                .warningRows(warned)
                .issues(tally.top(MAX_ISSUES_PER_TABLE))
                .elapsedMs(System.currentTimeMillis() - startedAt)
                .build();
    }

    // --- helpers -------------------------------------------------------------------------------

    /**
     * The tables in the order a run would write them, which is the order the report reads in.
     *
     * <p>Preflight already resolved it from the destination's foreign keys; falling back to the
     * profile's own order only matters when there is no dependency to respect.</p>
     */
    private List<TableMappingRes> inRunOrder(PreflightService.Resolved resolved) {
        if (resolved.tableOrder().isEmpty()) {
            return resolved.includedTables();
        }
        List<String> order = resolved.tableOrder();
        return resolved.includedTables().stream()
                .sorted(Comparator.comparingInt(table -> {
                    int position = order.indexOf(table.getDestinationTable().toLowerCase(Locale.ROOT));
                    return position < 0 ? order.size() : position;
                }))
                .toList();
    }

    private int runPosition(PreflightService.Resolved resolved, TableMappingRes table) {
        int position = resolved.tableOrder()
                .indexOf(table.getDestinationTable().toLowerCase(Locale.ROOT));
        return position < 0 ? 0 : position + 1;
    }

    private List<ColumnMappingRes> includedColumns(PreflightService.Resolved resolved,
                                                   TableMappingRes table) {
        return resolved.columnsByTable().getOrDefault(table.getId(), List.of()).stream()
                .filter(ColumnMappingRes::isIncluded)
                .sorted(Comparator.comparingInt(ColumnMappingRes::getOrdinalPosition))
                .toList();
    }

    private ColumnMappingRes columnFor(List<ColumnMappingRes> columns, String destinationColumn) {
        return columns.stream()
                .filter(column -> column.getDestinationColumn().equals(destinationColumn))
                .findFirst()
                .orElseThrow();
    }

    /** The first thing that would stop this value being written, for the preview's one-line cell. */
    private RowValidator.Finding firstBlocking(Object value, ColumnMappingRes mapping) {
        RowValidator.Finding notNull = validator.checkNotNull(value, mapping);
        if (notNull != null) {
            return notNull;
        }
        return validator.validate(value, mapping).stream()
                .filter(finding -> finding.severity().isBlocker())
                .findFirst()
                .orElse(null);
    }

    private String sourceLabel(ColumnMappingRes mapping) {
        return switch (mapping.getMappingType()) {
            case DIRECT, SPLIT, LOOKUP -> mapping.getSourceColumn();
            case MERGE -> mapping.getSourceColumns();
            case CONSTANT -> "constant";
            case EXPRESSION -> "expression";
        };
    }

    private String keyOf(Map<String, Object> row, List<String> columns) {
        List<String> parts = new ArrayList<>(columns.size());
        for (String column : columns) {
            Object value = row.get(column);
            if (value == null) {
                value = row.entrySet().stream()
                        .filter(entry -> entry.getKey().equalsIgnoreCase(column))
                        .map(Map.Entry::getValue)
                        .findFirst()
                        .orElse(null);
            }
            parts.add(String.valueOf(value));
        }
        return String.join(" | ", parts);
    }

    /**
     * §14 "Estimated Time".
     *
     * <p>The sample's rate applied to the whole, and honestly an order of magnitude rather than a
     * forecast - it excludes the writes, which are most of a real run's work. Reported anyway
     * because "a minute or a weekend" is a real question, and an answer wrong by half beats none.
     * Zero when nothing was sampled, rather than a number derived from dividing by nothing.</p>
     */
    private long extrapolate(long elapsedMs, long sampledRows, long estimatedTotalRows) {
        if (sampledRows <= 0 || estimatedTotalRows <= 0) {
            return 0;
        }
        return Math.round((double) elapsedMs / sampledRows * estimatedTotalRows);
    }

    private String text(Object value) {
        if (value == null) {
            return null;
        }
        String rendered = value instanceof byte[] bytes
                ? "<" + bytes.length + " bytes>" : String.valueOf(value);
        return rendered.length() <= SAMPLE_VALUE_LENGTH
                ? rendered : rendered.substring(0, SAMPLE_VALUE_LENGTH) + "…";
    }

    private List<String> splitCsv(String value) {
        if (value == null) {
            return List.of();
        }
        return java.util.Arrays.stream(value.split(","))
                .map(String::strip)
                .filter(part -> !part.isEmpty())
                .toList();
    }

    private String rootMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage() == null ? error.toString() : cause.getMessage();
    }

    /**
     * Counts problems by kind rather than listing them per row.
     *
     * <p>A dry run over a large table finds the same five problems thousands of times. A list of
     * thousands of failures is not a report - it is one sentence repeated until nobody reads it -
     * so what is kept is the kind, how often it happened, and one example to make it concrete.</p>
     */
    private final class IssueTally {

        private final Map<String, DryRunIssueRes> issues = new LinkedHashMap<>();

        private void add(MigrationErrorCategory category, IssueSeverity severity, String column,
                         String message, Object sampleValue, long occurrences) {
            String key = category + "|" + severity + "|" + column + "|" + message;
            DryRunIssueRes existing = issues.get(key);
            if (existing != null) {
                existing.setOccurrences(existing.getOccurrences() + occurrences);
                return;
            }
            issues.put(key, DryRunIssueRes.builder()
                    .category(category)
                    .severity(severity)
                    .columnName(column)
                    .message(message)
                    .occurrences(occurrences)
                    .sampleValue(text(sampleValue))
                    .build());
        }

        private void copyInto(IssueTally other) {
            issues.values().forEach(issue -> other.add(issue.getCategory(), issue.getSeverity(),
                    issue.getColumnName(), issue.getMessage(), issue.getSampleValue(),
                    issue.getOccurrences()));
        }

        /** Blockers first, then by how often each happened - the order they should be fixed in. */
        private List<DryRunIssueRes> top(int limit) {
            return issues.values().stream()
                    .sorted(Comparator
                            .comparing((DryRunIssueRes issue) -> issue.getSeverity().isBlocker() ? 0 : 1)
                            .thenComparing(DryRunIssueRes::getOccurrences, Comparator.reverseOrder()))
                    .limit(limit)
                    .toList();
        }
    }
}
