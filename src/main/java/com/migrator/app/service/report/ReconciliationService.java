package com.migrator.app.service.report;

import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.dto.res.report.ReconciliationRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.entity.migration.MigrationRunTable;
import com.migrator.app.enums.report.ReconcileVerdict;
import com.migrator.app.repo.migration.MigrationIdMapRepository;
import com.migrator.app.repo.migration.MigrationRunTableRepository;
import com.migrator.app.service.connection.DynamicDataSourceService;
import com.migrator.app.service.migration.PreflightService;
import com.migrator.app.service.migration.source.SourceHandle;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Post-migration verification (platform review §41).
 *
 * <p>The only thing in this application that checks a migration by looking at the databases rather
 * than by reading its own records. Everything else - the run counters, the summary, the failure
 * report - is this platform reporting what it believes it did. The review's sentence is the reason
 * this exists: <i>"a run that reports success without reconciling has only proved that no statement
 * raised an error."</i></p>
 *
 * <h3>What it compares, and why not the obvious thing</h3>
 * <p>The obvious check is "count the source, count the destination, compare". It is wrong on any
 * table that already held rows, and on every table on a second run - both of which are normal - and
 * a check that cries wolf on normal situations is one that gets switched off.</p>
 *
 * <p>So the comparison is between what the run's <em>arithmetic</em> says it should have written
 * ({@code source − failed − skipped}) and what the identity map says it <em>did</em> write. The
 * identity map holds exactly the keys this run created, so it isolates this run from everything else
 * in the table. The destination's total row count is still reported, as context rather than as
 * evidence.</p>
 *
 * <h3>The checksum</h3>
 * <p>Counts prove the right number of rows arrived. They cannot prove the values did, and the case
 * that matters is a migration that moved every invoice and truncated the pennies - which passes a
 * count check and fails an audit. Where a table names a numeric column, its total is summed on both
 * sides and compared.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReconciliationService {

    /**
     * Identifiers are validated before they are quoted and interpolated.
     *
     * <p>They come from the profile rather than from a request, and {@code MappingService} already
     * refused anything else on save - but this class builds {@code count(*)} and {@code sum(...)}
     * statements by concatenation, which is the one place in the codebase where a bad identifier
     * would become SQL. Checking here costs nothing and means the guarantee does not depend on
     * every future caller of this class.</p>
     */
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_$]{0,62}");

    private final MigrationRunTableRepository runTableRepository;
    private final MigrationIdMapRepository idMapRepository;
    private final DynamicDataSourceService dataSourceService;

    /**
     * Reconciles every table pairing in a finished run.
     *
     * <p>One table failing to verify never stops the others: a reconciliation report that gave up at
     * the first dropped table would hide the state of everything after it, which is the opposite of
     * what somebody signing off a migration needs.</p>
     */
    public List<ReconciliationRes.TableReconcileRes> reconcile(MigrationRun run,
                                                               PreflightService.Resolved resolved) {
        Map<Long, MigrationRunTable> byMapping = new LinkedHashMap<>();
        runTableRepository.findByRun(run.getId())
                .forEach(table -> byMapping.put(table.getTableMappingId(), table));

        List<ReconciliationRes.TableReconcileRes> results = new ArrayList<>();
        for (TableMappingRes mapping : resolved.includedTables()) {
            results.add(reconcileTable(run, resolved, mapping, byMapping.get(mapping.getId())));
        }
        return results;
    }

    private ReconciliationRes.TableReconcileRes reconcileTable(MigrationRun run,
                                                               PreflightService.Resolved resolved,
                                                               TableMappingRes mapping,
                                                               MigrationRunTable runTable) {
        ReconciliationRes.TableReconcileRes.TableReconcileResBuilder result =
                ReconciliationRes.TableReconcileRes.builder()
                        .sourceTable(mapping.getSourceTable())
                        .destinationTable(mapping.getDestinationTable())
                        .logicalEntity(mapping.getLogicalEntity())
                        .checksumColumn(mapping.getReconcileChecksumColumn())
                        .failedRows(runTable == null ? 0 : runTable.getFailedRows())
                        .skippedRows(runTable == null ? 0 : runTable.getSkippedRows());

        if (runTable == null) {
            return result.verdict(ReconcileVerdict.NOT_VERIFIED)
                    .detail("This mapping has no row in the run, so there is nothing to reconcile "
                            + "it against. It was added to the profile after the run finished.")
                    .build();
        }

        Long sourceRows = countSource(resolved.source(), mapping);
        Long destinationRows = countDestination(resolved.destination(), mapping);
        result.sourceRows(sourceRows).destinationRows(destinationRows);

        if (sourceRows == null || destinationRows == null) {
            return result.verdict(ReconcileVerdict.NOT_VERIFIED)
                    .detail(sourceRows == null
                            ? "The source dataset could not be counted - it may have been dropped "
                              + "or renamed since the run."
                            : "The destination table could not be counted - it may have been "
                              + "dropped or renamed since the run.")
                    .build();
        }

        // Without a logical entity there is no identity-map trail, so there is no way to tell this
        // run's rows from anything else in the table. Saying so beats comparing against a total
        // that legitimately includes rows this run never touched.
        if (mapping.getLogicalEntity() == null) {
            return result.verdict(ReconcileVerdict.NOT_VERIFIED)
                    .detail("This table has no logical entity, so the rows this run wrote cannot be "
                            + "told apart from rows already in the destination. Set one on the "
                            + "mapping to make this table reconcilable.")
                    .build();
        }

        long writtenByRun =
                idMapRepository.countByRunAndEntity(run.getId(), mapping.getLogicalEntity());
        long expected = Math.max(0,
                sourceRows - runTable.getFailedRows() - runTable.getSkippedRows());
        long delta = writtenByRun - expected;
        result.writtenByRun(writtenByRun).expectedRows(expected).rowDelta(delta);

        List<String> problems = new ArrayList<>();
        if (delta != 0) {
            problems.add(delta < 0
                    ? Math.abs(delta) + " row(s) fewer were written than the run accounts for"
                    : delta + " row(s) more were written than the run accounts for");
        }

        // The checksum, where one is configured. Only attempted once the counts are known, because
        // a sum that differs is far easier to interpret alongside a count that does not.
        String checksumColumn = mapping.getReconcileChecksumColumn();
        if (checksumColumn != null && !checksumColumn.isBlank()) {
            BigDecimal sourceSum = sumSource(resolved.source(), mapping, checksumColumn);
            BigDecimal destinationSum =
                    sumDestination(resolved.destination(), mapping, checksumColumn);
            result.sourceChecksum(sourceSum).destinationChecksum(destinationSum);

            if (sourceSum == null || destinationSum == null) {
                problems.add("the " + checksumColumn + " total could not be read on both sides, so "
                        + "values were not verified");
            } else if (sourceSum.compareTo(destinationSum) != 0) {
                problems.add("the " + checksumColumn + " total differs: " + sourceSum
                        + " in the source against " + destinationSum + " in the destination");
            }
        }

        if (problems.isEmpty()) {
            return result.verdict(ReconcileVerdict.MATCHED)
                    .detail(checksumColumn == null || checksumColumn.isBlank()
                            ? "Row counts agree. No checksum column is configured, so values were "
                              + "not verified - only that the right number of rows arrived."
                            : "Row counts and the " + checksumColumn + " total both agree.")
                    .build();
        }
        // A checksum that could not be read is a gap in the check, not evidence of a fault; a count
        // that does not add up is a fault. Distinguishing them keeps MISMATCH meaning something.
        boolean isFault = delta != 0
                || problems.stream().anyMatch(problem -> problem.contains("differs"));
        return result.verdict(isFault ? ReconcileVerdict.MISMATCH : ReconcileVerdict.NOT_VERIFIED)
                .detail(capitalise(String.join("; ", problems)) + ".")
                .build();
    }

    // --- counting, on both sides -----------------------------------------------------------------

    /**
     * An exact count of the source dataset.
     *
     * <p>Exact, unlike the planner's estimate the progress bar uses. An estimate is the right answer
     * for a denominator nobody audits and the wrong one here - reconciliation that reported a
     * mismatch because {@code pg_class.reltuples} was stale would be worse than useless.</p>
     *
     * <p>Only a database source can be counted this way. A workbook's row count is exact already and
     * is recorded on the sheet, which the caller has; a sheet cannot change after upload.</p>
     */
    private Long countSource(SourceHandle source, TableMappingRes mapping) {
        if (!source.kind().isDatabase()) {
            // Excel: the sheet's stored row count is exact and the file is immutable.
            return null;
        }
        return count(source.requireConnection(), mapping.getSourceSchema(),
                mapping.getSourceTable());
    }

    private Long countDestination(DbConnection destination, TableMappingRes mapping) {
        return count(destination, mapping.getDestinationSchema(), mapping.getDestinationTable());
    }

    private Long count(DbConnection connection, String schema, String table) {
        if (!IDENTIFIER.matcher(table).matches()
                || (schema != null && !IDENTIFIER.matcher(schema).matches())) {
            return null;
        }
        try {
            JdbcTemplate jdbc = dataSourceService.jdbcTemplate(connection);
            return jdbc.queryForObject("select count(*) from " + qualify(schema, table), Long.class);
        } catch (RuntimeException e) {
            log.debug("Could not count {}: {}", table, e.getMessage());
            return null;
        }
    }

    private BigDecimal sumSource(SourceHandle source, TableMappingRes mapping, String column) {
        if (!source.kind().isDatabase()) {
            return null;
        }
        return sum(source.requireConnection(), mapping.getSourceSchema(), mapping.getSourceTable(),
                column);
    }

    /**
     * The same column name is summed on both sides, which is a real limitation and is stated rather
     * than worked around: a checksum only makes sense over a value carried across unchanged, and a
     * column that was renamed on the way is a column whose total this cannot compare.
     */
    private BigDecimal sumDestination(DbConnection destination, TableMappingRes mapping,
                                      String column) {
        return sum(destination, mapping.getDestinationSchema(), mapping.getDestinationTable(),
                column);
    }

    private BigDecimal sum(DbConnection connection, String schema, String table, String column) {
        if (!IDENTIFIER.matcher(table).matches() || !IDENTIFIER.matcher(column).matches()
                || (schema != null && !IDENTIFIER.matcher(schema).matches())) {
            return null;
        }
        try {
            JdbcTemplate jdbc = dataSourceService.jdbcTemplate(connection);
            // coalesce so an empty table sums to zero rather than null, which would otherwise read
            // as "could not be checked" when it was checked and the answer was nothing.
            BigDecimal value = jdbc.queryForObject(
                    "select coalesce(sum(\"" + column + "\"), 0) from " + qualify(schema, table),
                    BigDecimal.class);
            return value;
        } catch (RuntimeException e) {
            log.debug("Could not sum {}.{}: {}", table, column, e.getMessage());
            return null;
        }
    }

    private String qualify(String schema, String table) {
        return schema == null || schema.isBlank()
                ? "\"" + table + "\""
                : "\"" + schema + "\".\"" + table + "\"";
    }

    private String capitalise(String text) {
        return text.isEmpty() ? text
                : text.substring(0, 1).toUpperCase(Locale.ROOT) + text.substring(1);
    }
}
