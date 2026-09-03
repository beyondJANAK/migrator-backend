package com.migrator.app.service.migration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.profile.ColumnMappingRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.entity.migration.MigrationFailedRecord;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.entity.migration.MigrationRunTable;
import com.migrator.app.entity.profile.MigrationProfile;
import com.migrator.app.enums.migration.FailureKind;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import com.migrator.app.enums.migration.MigrationStatus;
import com.migrator.app.enums.migration.RunTableStatus;
import com.migrator.app.enums.profile.ResolvePhase;
import com.migrator.app.repo.migration.MigrationFailedRecordRepository;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.repo.migration.MigrationRunTableRepository;
import com.migrator.app.repo.profile.MigrationProfileRepository;
import com.migrator.app.service.notification.MigrationNotifier;
import com.migrator.app.service.migration.source.SourceReader;
import com.migrator.app.service.migration.source.SourceReaders;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The engine (Project_Requirement.md §15).
 *
 * <p>Runs on the bounded {@code migrationExecutor}, so a fixed number of migrations are in flight at
 * once and the rest wait in its queue - an in-process job queue, which is all the MVP needs and one
 * fewer moving part than a broker.</p>
 *
 * <h3>The loop</h3>
 * <p>Tables in the order the destination's foreign keys demand, parents first. Within a table,
 * batches read by keyset. Within a batch, each row composed, validated and written individually so
 * one bad row is a failed record rather than nine hundred and ninety-nine lost good ones. After each
 * batch: counts and the checkpoint committed together, progress published, and the pause and cancel
 * flags checked. Then, once every table is written, the deferred second pass fills the columns that
 * were left null so a cycle could be written at all.</p>
 *
 * <h3>Stopping</h3>
 * <p>Pause and cancel are requests, not interrupts. They are honoured at a batch boundary, because
 * a run torn down mid-batch would leave rows the checkpoint does not know about - and the next
 * attempt would either duplicate them or skip them. The checkpoint is a row, not a parked thread, so
 * a paused run survives an application restart.</p>
 *
 * <h3>What it does not do</h3>
 * <p>The platform review's §38 asks for atomicity per <i>logical source record</i> - one customer,
 * its address and its phone committing together. That is not achievable in a table-at-a-time engine,
 * and table-at-a-time is what foreign-key ordering requires: parents are written before children, so
 * the fragments of one source record are necessarily written in different passes, minutes apart. The
 * guarantee here is one level down and is the one that can actually be kept: <b>each row is atomic,
 * and a batch commits together</b>. The divergence is recorded in {@code docs/PLATFORM_REVIEW.md}
 * rather than left as a claim this class does not honour.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MigrationOrchestrator {

    /** How often the run row is re-read to see whether someone asked it to stop. Every batch. */
    private static final int MAX_FAILED_RECORDS_PER_RUN = 50_000;

    private final MigrationRunRepository runRepository;
    private final MigrationRunTableRepository runTableRepository;
    private final MigrationFailedRecordRepository failedRecordRepository;
    private final MigrationProfileRepository profileRepository;
    private final PreflightService preflightService;
    private final SourceReaders readers;
    private final DestinationWriter writer;
    private final RowComposer composer;
    private final RowWriter rowWriter;
    private final LookupResolver lookupResolver;
    private final IdentityMapService identityMapService;
    private final RunProgressPublisher progressPublisher;
    private final MigrationNotifier notifier;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;

    /**
     * Executes one run, start to finish.
     *
     * <p>{@code @Async} on the migration executor: the HTTP request that started this returned long
     * ago. Nothing here throws to a caller, because there is no caller - every failure ends up on
     * the run row, which is the only thing anyone can look at afterwards.</p>
     */
    @Async("migrationExecutor")
    public void execute(Long runId) {
        MigrationRun run = runRepository.findById(runId).orElse(null);
        if (run == null) {
            log.warn("Run {} disappeared before it started", runId);
            return;
        }
        try {
            runTables(run);
        } catch (RuntimeException e) {
            log.error("Run {} failed: {}", runId, e.getMessage(), e);
            fail(run, rootMessage(e));
        } finally {
            progressPublisher.forget(runId);
        }
    }

    // --- the run ---------------------------------------------------------------------------------

    private void runTables(MigrationRun run) {
        // The engine variant: there is no request on this thread, so the caller-reachability check
        // has nothing to check against. It was answered when the run was started.
        PreflightService.Resolved resolved =
                preflightService.resolveForEngine(run.getProjectId(), run.getProfileId());

        // Preflight is not optional and not a separate feature someone might have skipped. The
        // failure it catches - a destination column dropped since the profile was written - would
        // otherwise be discovered as an identical error on every one of a million rows.
        if (!resolved.canProceed()) {
            fail(run, "Preflight found "
                    + resolved.preflight().getBlockerCount()
                    + " blocking problem(s). Nothing was written.");
            return;
        }

        MigrationProfile profile = resolved.profile();
        List<TableMappingRes> ordered = inRunOrder(resolved);

        run.setStatus(MigrationStatus.RUNNING);
        run.setStartedAt(run.getStartedAt() == null ? LocalDateTime.now() : run.getStartedAt());
        run.setMappingSnapshot(snapshot(resolved, ordered));
        List<MigrationRunTable> runTables = prepareTables(run, resolved, ordered);
        run.setTotalRows(runTables.stream().mapToLong(MigrationRunTable::getEstimatedRows).sum());
        runRepository.save(run);
        progressPublisher.publishNow(run, null);
        // §21 "Migration Started". After the row is saved, so the notification can never describe a
        // run that does not exist yet - and it is the run's own columns being quoted.
        notifier.started(run);

        IdentityMapService.Session identityMap =
                identityMapService.open(run.getId(), run.getResumedFromRunId());
        LookupResolver.Session lookups = lookupResolver.open(resolved.destination());

        Map<Long, TableMappingRes> mappingById = new LinkedHashMap<>();
        ordered.forEach(table -> mappingById.put(table.getId(), table));

        for (MigrationRunTable runTable : runTables) {
            if (stopRequested(run)) {
                break;
            }
            // A resume walks the same list; a table an earlier attempt finished is passed over
            // rather than re-read, which is what makes resuming cheap as well as correct.
            if (runTable.getStatus() == RunTableStatus.COMPLETED) {
                continue;
            }
            TableMappingRes mapping = mappingById.get(runTable.getTableMappingId());
            if (mapping == null) {
                // The profile changed under a paused run. The snapshot says what it used to say;
                // silently migrating something else would be worse than stopping.
                runTable.setStatus(RunTableStatus.SKIPPED);
                runTable.setErrorMessage("This mapping is no longer in the profile.");
                runTableRepository.save(runTable);
                continue;
            }
            migrateTable(run, runTable, mapping, resolved, identityMap, lookups);
        }

        if (!stopRequested(run)) {
            // §4 - the second pass, after every row exists. Only now can a self-reference or a
            // mutual reference be filled, which is the whole reason a column may be deferred.
            for (MigrationRunTable runTable : runTables) {
                if (stopRequested(run) || runTable.isDeferredDone()) {
                    continue;
                }
                TableMappingRes mapping = mappingById.get(runTable.getTableMappingId());
                if (mapping != null) {
                    fillDeferred(run, runTable, mapping, resolved, identityMap);
                }
            }
        }
        settle(run);
    }

    /**
     * One table pairing, batch by batch.
     *
     * <p>Everything that can go wrong with a row is caught here and turned into a failed record. A
     * migration that stopped at the first bad row would be unusable on real data, where a handful of
     * rows in a million are always wrong - and §16 exists precisely so those can be fixed and
     * retried afterwards rather than blocking everything behind them.</p>
     */
    private void migrateTable(MigrationRun run, MigrationRunTable runTable, TableMappingRes mapping,
                              PreflightService.Resolved resolved,
                              IdentityMapService.Session identityMap,
                              LookupResolver.Session lookups) {
        List<ColumnMappingRes> allColumns = includedColumns(resolved, mapping);
        // Deferred columns are excluded from the first pass by definition: they are the ones written
        // null now and filled once every row exists.
        List<ColumnMappingRes> firstPass = allColumns.stream()
                .filter(column -> column.getResolvePhase() != ResolvePhase.DEFERRED)
                .toList();

        SourceReader reader = readers.forSource(resolved.source());
        List<SchemaColumnRes> sourceSchema =
                resolved.sourceColumns().getOrDefault(mapping.getSourceTable(), List.of());
        List<SchemaColumnRes> destinationSchema =
                resolved.destinationColumns().getOrDefault(mapping.getDestinationTable(), List.of());

        String keyColumn = runTable.getKeyColumn() != null
                ? runTable.getKeyColumn()
                : reader.keyColumnFor(resolved.source(), mapping, sourceSchema);
        DestinationWriter.Session write = writer.open(resolved.destination(), mapping,
                firstPass.stream().map(ColumnMappingRes::getDestinationColumn).toList(),
                destinationSchema);

        runTable.setStatus(RunTableStatus.RUNNING);
        runTable.setKeyColumn(keyColumn);
        runTable.setStartedAt(runTable.getStartedAt() == null
                ? LocalDateTime.now() : runTable.getStartedAt());
        runTableRepository.save(runTable);

        run.setCurrentTable(mapping.getSourceTable() + " -> " + mapping.getDestinationTable());
        progressPublisher.publishNow(run, run.getCurrentTable());

        int batchSize = Math.max(1, resolved.profile().getBatchSize());
        String afterKey = runTable.getLastKey();

        try {
            while (true) {
                SourceReader.Batch batch = reader.read(resolved.source(), mapping,
                        resolved.sourceColumns(), keyColumn, afterKey, batchSize);
                if (batch.isEmpty()) {
                    break;
                }

                BatchOutcome outcome = writeBatch(run, runTable, mapping, firstPass, batch,
                        write, identityMap, lookups, keyColumn);
                afterKey = batch.lastKey();

                applyCounts(run, runTable, outcome, afterKey);
                progressPublisher.publish(run, run.getCurrentTable());

                // A table with no key column is read in one unpaginated statement, so one pass is
                // the whole table - looping again would read it a second time.
                if (keyColumn == null || batch.rows().size() < batchSize) {
                    break;
                }
                if (stopRequested(reload(run))) {
                    return;
                }
            }
            write.resetSequence();
            runTable.setStatus(RunTableStatus.COMPLETED);
            runTable.setFinishedAt(LocalDateTime.now());
            runTableRepository.save(runTable);
        } catch (RuntimeException e) {
            // Not a row failing - the table itself cannot be processed. The run continues to the
            // next table, because a destination that lost one table has usually kept the others.
            log.error("Table {} in run {} failed: {}", mapping.getSourceTable(), run.getId(),
                    e.getMessage(), e);
            runTable.setStatus(RunTableStatus.FAILED);
            runTable.setErrorMessage(rootMessage(e));
            runTable.setFinishedAt(LocalDateTime.now());
            runTableRepository.save(runTable);
        }
    }

    /** What one batch did, before it is folded into the run's counters. */
    private record BatchOutcome(long processed, long succeeded, long failed, long skipped) {
    }

    /**
     * Composes and writes one batch, in one transaction.
     *
     * <p>The transaction spans the destination writes <b>and</b> the identity-map rows for the same
     * batch. That pairing is the point: if they could commit separately, a crash in between would
     * leave rows in the destination the map has no record of, and the next attempt would write them
     * again - which is exactly the duplication the map exists to prevent.</p>
     */
    private BatchOutcome writeBatch(MigrationRun run, MigrationRunTable runTable,
                                    TableMappingRes mapping, List<ColumnMappingRes> columns,
                                    SourceReader.Batch batch,
                                    DestinationWriter.Session write,
                                    IdentityMapService.Session identityMap,
                                    LookupResolver.Session lookups,
                                    String keyColumn) {
        return transactionTemplate.execute(status -> {
            long succeeded = 0;
            long failed = 0;
            long skipped = 0;
            List<MigrationFailedRecord> failures = new ArrayList<>();

            for (Map<String, Object> row : batch.rows()) {
                RowResult result = writeRow(run, runTable, mapping, columns, row, write,
                        identityMap, lookups, keyColumn);
                switch (result.kind()) {
                    case SUCCEEDED -> succeeded++;
                    case SKIPPED -> skipped++;
                    case FAILED -> {
                        failed++;
                        if (failures.size() + run.getFailedRows() < MAX_FAILED_RECORDS_PER_RUN) {
                            failures.add(result.failure());
                        }
                    }
                }
            }
            identityMap.flush();
            if (!failures.isEmpty()) {
                failedRecordRepository.saveAll(failures);
            }
            return new BatchOutcome(batch.rows().size(), succeeded, failed, skipped);
        });
    }

    private enum RowKind { SUCCEEDED, SKIPPED, FAILED }

    private record RowResult(RowKind kind, MigrationFailedRecord failure) {

        static RowResult ok() {
            return new RowResult(RowKind.SUCCEEDED, null);
        }

        static RowResult skip() {
            return new RowResult(RowKind.SKIPPED, null);
        }
    }

    /**
     * One source row, through the shared {@link RowWriter}, plus the bookkeeping that is this
     * class's own: naming the row in a failed record if it did not make it.
     */
    private RowResult writeRow(MigrationRun run, MigrationRunTable runTable, TableMappingRes mapping,
                               List<ColumnMappingRes> columns, Map<String, Object> row,
                               DestinationWriter.Session write,
                               IdentityMapService.Session identityMap,
                               LookupResolver.Session lookups, String keyColumn) {
        RowWriter.Outcome outcome =
                rowWriter.write(row, mapping, columns, write, identityMap, lookups);
        return switch (outcome.kind()) {
            case WRITTEN -> RowResult.ok();
            case SKIPPED -> RowResult.skip();
            case FAILED -> new RowResult(RowKind.FAILED, failedRecord(run, runTable, mapping, row,
                    keyColumn == null ? null : String.valueOf(row.get(keyColumn)), outcome));
        };
    }

    /**
     * §4 - the second pass over one table, filling the columns that were deferred.
     *
     * <p>Re-reads the source, because the values being written come from source rows the first pass
     * has already gone past. Each row's destination key is found through the identity map, which is
     * the only thing that still connects the two sides once the keys have diverged.</p>
     */
    private void fillDeferred(MigrationRun run, MigrationRunTable runTable, TableMappingRes mapping,
                              PreflightService.Resolved resolved,
                              IdentityMapService.Session identityMap) {
        List<ColumnMappingRes> deferred = includedColumns(resolved, mapping).stream()
                .filter(column -> column.getResolvePhase() == ResolvePhase.DEFERRED)
                .toList();
        if (deferred.isEmpty()) {
            runTable.setDeferredDone(true);
            runTableRepository.save(runTable);
            return;
        }
        if (mapping.getLogicalEntity() == null || mapping.getSourceBusinessKey() == null) {
            // Without a business key there is no way back from a source row to the destination row
            // it became, so there is nothing to update. Preflight refuses this combination.
            runTable.setErrorMessage("Deferred columns need a logical entity and a business key.");
            runTableRepository.save(runTable);
            return;
        }

        SourceReader reader = readers.forSource(resolved.source());
        List<SchemaColumnRes> sourceSchema =
                resolved.sourceColumns().getOrDefault(mapping.getSourceTable(), List.of());
        List<SchemaColumnRes> destinationSchema =
                resolved.destinationColumns().getOrDefault(mapping.getDestinationTable(), List.of());
        String keyColumn = reader.keyColumnFor(resolved.source(), mapping, sourceSchema);
        DestinationWriter.Session write = writer.open(resolved.destination(), mapping,
                deferred.stream().map(ColumnMappingRes::getDestinationColumn).toList(),
                destinationSchema);
        LookupResolver.Session lookups = lookupResolver.open(resolved.destination());

        run.setCurrentTable(mapping.getDestinationTable() + " (second pass)");
        progressPublisher.publishNow(run, run.getCurrentTable());

        int batchSize = Math.max(1, resolved.profile().getBatchSize());
        String afterKey = null;
        while (true) {
            SourceReader.Batch batch = reader.read(resolved.source(), mapping,
                    resolved.sourceColumns(), keyColumn, afterKey, batchSize);
            if (batch.isEmpty()) {
                break;
            }
            transactionTemplate.executeWithoutResult(status -> {
                for (Map<String, Object> row : batch.rows()) {
                    try {
                        String hash = identityMapService.hash(
                                rowWriter.businessKeyValues(row, mapping.getSourceBusinessKey()));
                        Optional<String> destinationKey =
                                identityMap.find(mapping.getLogicalEntity(), hash);
                        if (destinationKey.isEmpty()) {
                            // The row never made it in the first pass; there is nothing to fill.
                            continue;
                        }
                        Map<String, Object> values = new LinkedHashMap<>();
                        for (RowComposer.ComposedValue value : composer.compose(row, deferred,
                                (column, sourceValue) -> rowWriter.resolveLookup(
                                        column, sourceValue, identityMap, lookups))) {
                            if (!value.failed()) {
                                values.put(value.destinationColumn(), value.after());
                            }
                        }
                        if (!values.isEmpty()) {
                            write.fillDeferred(destinationKey.get(), values);
                        }
                    } catch (RuntimeException e) {
                        log.debug("Deferred fill failed for a row of {}: {}",
                                mapping.getSourceTable(), e.getMessage());
                    }
                }
            });
            afterKey = batch.lastKey();
            if (keyColumn == null || batch.rows().size() < batchSize) {
                break;
            }
        }
        runTable.setDeferredDone(true);
        runTableRepository.save(runTable);
    }

    // --- run bookkeeping ---------------------------------------------------------------------------

    /**
     * The run's tables, created on a first attempt and re-read on a resume.
     *
     * <p>Re-read rather than recreated, because their {@code lastKey} is the checkpoint. Throwing
     * them away and starting again is exactly what a resume must not do.</p>
     */
    private List<MigrationRunTable> prepareTables(MigrationRun run,
                                                  PreflightService.Resolved resolved,
                                                  List<TableMappingRes> ordered) {
        List<MigrationRunTable> existing = runTableRepository.findByRun(run.getId());
        if (!existing.isEmpty()) {
            return existing;
        }
        List<MigrationRunTable> created = new ArrayList<>();
        int order = 0;
        for (TableMappingRes mapping : ordered) {
            created.add(MigrationRunTable.builder()
                    .runId(run.getId())
                    .tableMappingId(mapping.getId())
                    .sourceTable(mapping.getSourceTable())
                    .destinationTable(mapping.getDestinationTable())
                    .runOrder(order++)
                    .status(RunTableStatus.PENDING)
                    .estimatedRows(readers.forSource(resolved.source())
                            .estimateRows(resolved.source(), mapping))
                    .build());
        }
        return runTableRepository.saveAll(created);
    }

    /**
     * Counts and checkpoint, committed together after every batch.
     *
     * <p>Its own transaction, separate from the batch's, so the checkpoint records what was actually
     * committed. Driven through {@link TransactionTemplate} rather than {@code @Transactional}: this
     * is called from {@code migrateTable} in this same class, and a Spring proxy only intercepts
     * calls arriving from outside the bean - the annotation would have been silently inert, which is
     * the worst kind of wrong for a durability guarantee.</p>
     */
    private void applyCounts(MigrationRun run, MigrationRunTable runTable, BatchOutcome outcome,
                             String lastKey) {
        transactionTemplate.executeWithoutResult(status -> saveCounts(run, runTable, outcome, lastKey));
    }

    private void saveCounts(MigrationRun run, MigrationRunTable runTable, BatchOutcome outcome,
                            String lastKey) {
        // The run table row is written only by this thread, so saving it whole is safe.
        runTable.setProcessedRows(runTable.getProcessedRows() + outcome.processed());
        runTable.setSuccessRows(runTable.getSuccessRows() + outcome.succeeded());
        runTable.setFailedRows(runTable.getFailedRows() + outcome.failed());
        runTable.setSkippedRows(runTable.getSkippedRows() + outcome.skipped());
        runTable.setLastKey(lastKey);
        runTableRepository.save(runTable);

        // The run row is not: a request thread may have just written PAUSING or CANCELLING to it,
        // and saving the whole entity here would write back the status this thread read minutes
        // ago - so the run would acknowledge a pause and then never pause.
        runRepository.addProgress(run.getId(), outcome.processed(), outcome.succeeded(),
                outcome.failed(), outcome.skipped(), run.getCurrentTable());

        // The in-memory copy is kept in step purely so the progress frames read correctly.
        run.setProcessedRows(run.getProcessedRows() + outcome.processed());
        run.setSuccessRows(run.getSuccessRows() + outcome.succeeded());
        run.setFailedRows(run.getFailedRows() + outcome.failed());
        run.setSkippedRows(run.getSkippedRows() + outcome.skipped());
    }

    /** Re-reads the run row, which is how a pause or cancel request reaches this thread. */
    private MigrationRun reload(MigrationRun run) {
        MigrationRun fresh = runRepository.findById(run.getId()).orElse(run);
        run.setStatus(fresh.getStatus());
        return run;
    }

    private boolean stopRequested(MigrationRun run) {
        MigrationStatus status = reload(run).getStatus();
        return status == MigrationStatus.PAUSING || status == MigrationStatus.CANCELLING;
    }

    /** Moves a stopping run to its settled state, or completes it. */
    private void settle(MigrationRun run) {
        MigrationStatus status = reload(run).getStatus();
        run.setStatus(switch (status) {
            case PAUSING -> MigrationStatus.PAUSED;
            case CANCELLING -> MigrationStatus.CANCELLED;
            default -> MigrationStatus.COMPLETED;
        });
        run.setFinishedAt(run.getStatus().isTerminal() ? LocalDateTime.now() : null);
        run.setCurrentTable(null);
        writeStatus(run);
    }

    private void fail(MigrationRun run, String message) {
        run.setStatus(MigrationStatus.FAILED);
        run.setErrorMessage(message);
        run.setFinishedAt(LocalDateTime.now());
        run.setCurrentTable(null);
        writeStatus(run);
    }

    /** Writes the status columns only, for the same reason the counters are written separately. */
    private void writeStatus(MigrationRun run) {
        runRepository.updateStatus(run.getId(), run.getStatus().name(), run.getFinishedAt(),
                run.getCurrentTable(), run.getErrorMessage());
        progressPublisher.publishNow(run, null);
        // §21 "Migration Completed" / "Migration Failed". Here rather than in settle() and fail()
        // separately, because this is the one line every terminal state already funnels through - a
        // second call site is a second place for a future status to be forgotten. The notifier
        // decides which of them is worth saying anything about; paused and cancelled are not.
        if (run.getStatus().isTerminal()) {
            notifier.finished(run);
        }
    }

    // --- helpers -------------------------------------------------------------------------------------

    private List<TableMappingRes> inRunOrder(PreflightService.Resolved resolved) {
        if (resolved.tableOrder().isEmpty()) {
            return resolved.includedTables();
        }
        List<String> order = resolved.tableOrder();
        return resolved.includedTables().stream()
                .sorted(java.util.Comparator.comparingInt(table -> {
                    int position = order.indexOf(
                            table.getDestinationTable().toLowerCase(Locale.ROOT));
                    return position < 0 ? order.size() : position;
                }))
                .toList();
    }

    private List<ColumnMappingRes> includedColumns(PreflightService.Resolved resolved,
                                                   TableMappingRes mapping) {
        return resolved.columnsByTable().getOrDefault(mapping.getId(), List.of()).stream()
                .filter(ColumnMappingRes::isIncluded)
                .sorted(java.util.Comparator.comparingInt(ColumnMappingRes::getOrdinalPosition))
                .toList();
    }

    private ColumnMappingRes columnFor(List<ColumnMappingRes> columns, String destinationColumn) {
        return columns.stream()
                .filter(column -> column.getDestinationColumn().equals(destinationColumn))
                .findFirst()
                .orElseThrow();
    }

    /**
     * §16 - everything needed to understand and retry the record without the source database.
     *
     * <p>Which matters more than it sounds: a migration is often the last thing that happens before
     * a source system is switched off, and a failed record that can only be explained by going back
     * to it is one that can never be explained.</p>
     */
    private MigrationFailedRecord failedRecord(MigrationRun run, MigrationRunTable runTable,
                                               TableMappingRes mapping, Map<String, Object> row,
                                               String sourceReference, RowWriter.Outcome outcome) {
        return MigrationFailedRecord.builder()
                .runId(run.getId())
                .runTableId(runTable.getId())
                .tableMappingId(mapping.getId())
                .sourceTable(mapping.getSourceTable())
                .destinationTable(mapping.getDestinationTable())
                .sourceReference(sourceReference)
                .sourcePayload(toJson(row))
                // How far the row got before it was rejected. Null where it failed on the very
                // first column, which is informative in itself and not the same as an empty object.
                .transformedPayload(outcome.transformed().isEmpty()
                        ? null : toJson(outcome.transformed()))
                .errorCategory(outcome.errorCategory())
                .errorMessage(outcome.errorMessage())
                .errorCode(outcome.errorCode())
                .failureKind(outcome.errorCategory() == MigrationErrorCategory.RELATIONSHIP
                        ? FailureKind.DEPENDENCY : FailureKind.PRIMARY)
                .build();
    }

    /**
     * The resolved mapping as it was at start (platform review §33).
     *
     * <p>Stored whole rather than as a version number, because a run has to be explicable years
     * later and reconstructing a mapping from a chain of edits is exactly the kind of thing that
     * turns out to be impossible on the day it matters.</p>
     */
    private String snapshot(PreflightService.Resolved resolved, List<TableMappingRes> ordered) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("profileId", resolved.profile().getId());
        snapshot.put("profileVersion", resolved.profile().getVersion());
        snapshot.put("keyStrategy", resolved.profile().getKeyStrategy());
        snapshot.put("batchSize", resolved.profile().getBatchSize());
        snapshot.put("tableOrder", resolved.tableOrder());
        List<Map<String, Object>> tables = new ArrayList<>();
        for (TableMappingRes mapping : ordered) {
            Map<String, Object> table = new LinkedHashMap<>();
            table.put("tableMappingId", mapping.getId());
            table.put("sourceTable", mapping.getSourceTable());
            table.put("destinationTable", mapping.getDestinationTable());
            table.put("writeMode", mapping.getWriteMode());
            table.put("keyStrategy", mapping.getEffectiveKeyStrategy());
            table.put("logicalEntity", mapping.getLogicalEntity());
            table.put("sourceBusinessKey", mapping.getSourceBusinessKey());
            table.put("sourceJoins", mapping.getSourceJoins());
            table.put("columns", resolved.columnsByTable().getOrDefault(mapping.getId(), List.of()));
            tables.add(table);
        }
        snapshot.put("tables", tables);
        return toJson(snapshot);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException e) {
            // A row that will not serialise must not stop a migration, and the failed record is
            // still worth having without it.
            return null;
        }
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
