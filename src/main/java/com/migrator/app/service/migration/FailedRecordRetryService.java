package com.migrator.app.service.migration;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.migration.RetryOutcomeRes;
import com.migrator.app.dto.res.profile.ColumnMappingRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.entity.migration.MigrationFailedRecord;
import com.migrator.app.entity.migration.MigrationRecordEvent;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.enums.migration.FailedRecordStatus;
import com.migrator.app.enums.migration.FailureKind;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import com.migrator.app.enums.migration.RecordEventType;
import com.migrator.app.enums.profile.ResolvePhase;
import com.migrator.app.repo.migration.MigrationFailedRecordRepository;
import com.migrator.app.repo.migration.MigrationRecordEventRepository;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.service.access.ProjectAccess;
import com.migrator.app.service.notification.MigrationNotifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Retrying failed records (Project_Requirement.md §16).
 *
 * <p>A retry is the original attempt run again, not a second implementation of it. It goes through
 * the same {@link RowWriter} the engine uses, against the same profile, resolving foreign keys
 * through the same identity map - so a record that succeeds here is a record the engine would have
 * written, and there is no class of row that migrates correctly one way and incorrectly the other.
 * The only difference is where the source row comes from: the failed record's stored payload rather
 * than a live read, which is what lets a record be fixed after the source system has been switched
 * off.</p>
 *
 * <h3>Dependencies re-queue themselves</h3>
 * <p>A retry runs in two passes. The first is the records asked for. If any of them succeeded, the
 * second pass sweeps up the run's remaining {@code DEPENDENCY} failures - rows that failed only
 * because a row they point at failed - and tries those too.</p>
 *
 * <p>Nothing works out <em>which</em> dependencies were unblocked, and that is deliberate. The
 * question "is this record's parent there now?" has one authoritative answer, the identity map, and
 * the retry consults it anyway on the way through. Inferring the answer beforehand from error text
 * would be a second, worse copy of the same lookup that goes wrong the day an error message is
 * reworded. Trying them and letting the ones still blocked fail again costs a little and cannot be
 * wrong.</p>
 *
 * <h3>Bounded, and synchronous</h3>
 * <p>One request retries at most {@value #MAX_RETRY_PER_REQUEST} records and reports what it did.
 * A queue larger than that is retried a page at a time. This is the honest shape for the work: a
 * retry is a person fixing rows and watching what happens, in the hundreds rather than the millions,
 * and giving it the full background-run machinery - an executor slot, a progress socket, a
 * resumable checkpoint - would be a second engine to keep correct for a case that does not need
 * one.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FailedRecordRetryService {

    /** One request's worth. Enough for a person to work through; small enough to stay a request. */
    public static final int MAX_RETRY_PER_REQUEST = 1_000;

    private final MigrationRunRepository runRepository;
    private final ProjectAccess projectAccess;
    private final com.migrator.app.service.access.RunAccess runAccess;
    private final MigrationNotifier notifier;
    private final MigrationFailedRecordRepository failedRecordRepository;
    private final MigrationRecordEventRepository eventRepository;
    private final PreflightService preflightService;
    private final RowWriter rowWriter;
    private final RowComposer composer;
    private final DestinationWriter writer;
    private final IdentityMapService identityMapService;
    private final LookupResolver lookupResolver;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;
    private final ExecutionPlanService executionPlans;

    /**
     * Retries the given records, or every open failure in the run when {@code recordIds} is empty.
     *
     * <p>Refused while the run is still going. The engine holds its own destination writer and
     * identity-map session on another thread, and a retry writing the same tables underneath it
     * would race it for both - and could insert a row the engine is moments away from inserting
     * itself.</p>
     */
    @org.springframework.transaction.annotation.Transactional
    public RetryOutcomeRes retry(Long projectId, Long runId, List<Long> recordIds) {
        projectAccess.assertCanAccess(projectId);
        MigrationRun run = runAccess.require(projectId, runId);
        runAccess.lock(run);
        run = requireRetryableRun(projectId, runId);
        writer.assertExecutionWritable(run, runAccess.writableDestination(run));
        if (run.getRolledBackAt() != null) throw new BadRequestException("A rolled-back run cannot be retried.");

        List<MigrationFailedRecord> selected = recordIds == null || recordIds.isEmpty()
                ? failedRecordRepository.findRetryable(runId, "", MAX_RETRY_PER_REQUEST)
                : failedRecordRepository.findRetryableByIds(recordIds, runId);

        if (selected.size() > MAX_RETRY_PER_REQUEST) {
            throw new BadRequestException("A retry handles at most " + MAX_RETRY_PER_REQUEST
                    + " records at a time; " + selected.size() + " were selected.");
        }
        if (selected.isEmpty()) {
            return RetryOutcomeRes.builder()
                    .attempted(0).resolved(0).stillFailing(0).dependenciesRequeued(0)
                    .remaining(failedRecordRepository.countRetryable(runId, ""))
                    .build();
        }

        PreflightService.Resolved resolved =
                preflightService.resolveForEngine(projectId, run.getProfileId());
        executionPlans.assertMatches(run, resolved);
        if (!resolved.canProceed()) {
            throw new BadRequestException("The profile has "
                    + resolved.preflight().getBlockerCount()
                    + " blocking problem(s) and cannot write anything. Fix those first.");
        }

        try (Context context = new Context(resolved, run)) {
            Pass first = runPass(selected, context);

            // Only worth a second pass if something actually got written - nothing was unblocked
            // otherwise, and every dependency would fail again for exactly the reason it did before.
            int requeued = 0;
            if (first.resolved() > 0) {
                Set<Long> alreadyTried = new LinkedHashSet<>();
                selected.forEach(record -> alreadyTried.add(record.getId()));
                List<MigrationFailedRecord> dependants =
                        failedRecordRepository
                                .findRetryable(runId, FailureKind.DEPENDENCY.name(),
                                        MAX_RETRY_PER_REQUEST)
                                .stream()
                                .filter(record -> !alreadyTried.contains(record.getId()))
                                .toList();
                if (!dependants.isEmpty()) {
                    Pass second = runPass(dependants, context);
                    requeued = second.resolved();
                    return notified(run, outcome(runId, first, second, dependants.size(), requeued));
                }
            }
            return notified(run, outcome(runId, first, new Pass(0, 0), 0, requeued));
        }
    }

    /**
     * §21 "Retry Completed" - told to whoever asked for it, on the way out.
     *
     * <p>Here rather than in the controller because the outcome is assembled here and this is the
     * only path that produces one. It returns its argument so the two exits above stay single
     * expressions: a retry that notified is still just a retry that returned.</p>
     *
     * <p>Skipped when nothing was attempted. The early return above covers the "no records
     * selected" case, so reaching this always means work happened - but the guard stays, because a
     * notification saying a retry resolved nought of nought is the definition of noise.</p>
     */
    private RetryOutcomeRes notified(MigrationRun run, RetryOutcomeRes outcome) {
        if (outcome.getAttempted() > 0) {
            notifier.retryCompleted(projectAccess.userId(), run.getProjectId(), run.getId(),
                    run.getProfileName(), outcome);
        }
        return outcome;
    }

    // --- one pass over a set of records -----------------------------------------------------------

    private record Pass(int resolved, int stillFailing) {

        int attempted() {
            return resolved + stillFailing;
        }
    }

    /**
     * Runs a set of records, grouped by the table pairing they belong to.
     *
     * <p>Grouped because a {@link DestinationWriter.Session} is a prepared insert for one table.
     * The repository hands them back already ordered by table for this reason, so the grouping here
     * is a walk rather than a sort.</p>
     */
    private Pass runPass(List<MigrationFailedRecord> records, Context context) {
        Map<Long, List<MigrationFailedRecord>> byTable = new LinkedHashMap<>();
        for (MigrationFailedRecord record : records) {
            byTable.computeIfAbsent(record.getTableMappingId(), key -> new ArrayList<>()).add(record);
        }

        int resolved = 0;
        int stillFailing = 0;
        for (Map.Entry<Long, List<MigrationFailedRecord>> group : byTable.entrySet()) {
            TableMappingRes mapping = context.mapping(group.getKey());
            if (mapping == null) {
                // The mapping was removed from the profile after the run. There is nowhere to put
                // these rows and guessing would be worse than saying so.
                stillFailing += markUnretryable(group.getValue(),
                        "This table mapping is no longer in the profile, so the record cannot be "
                                + "retried against it.");
                continue;
            }
            Pass groupResult = runGroup(mapping, group.getValue(), context);
            resolved += groupResult.resolved();
            stillFailing += groupResult.stillFailing();
        }
        return new Pass(resolved, stillFailing);
    }

    /** Destination batches commit with their journal before application retry bookkeeping. */
    private Pass runGroup(TableMappingRes mapping, List<MigrationFailedRecord> records,
                          Context context) {
        List<ColumnMappingRes> columns = context.columns(mapping);
        List<SchemaColumnRes> destinationSchema = context.resolved.destinationColumns()
                .getOrDefault(mapping.getDestinationTable(), List.of());
        DestinationWriter.Session write = writer.open(context.resolved.destination(), mapping,
                columns.stream().map(ColumnMappingRes::getDestinationColumn).toList(),
                destinationSchema).execution(context.run.getExecutionId());

        return transactionTemplate.execute(status -> write.batch(() -> {
            int resolved = 0;
            int stillFailing = 0;
            List<MigrationRecordEvent> events = new ArrayList<>();

            for (MigrationFailedRecord record : records) {
                Map<String, Object> row = payloadOf(record);
                if (row == null) {
                    stillFailing++;
                    apply(record, events, null,
                            new RowWriter.Outcome(RowWriter.Kind.FAILED, Map.of(), null,
                                    MigrationErrorCategory.SCHEMA,
                                    "This record has no readable payload, so there is nothing to "
                                            + "retry. It was captured before the row could be read.",
                                    null));
                    continue;
                }
                write.sourceKey(record.getSourceReference());
                RowWriter.Outcome outcome = rowWriter.write(composer.toRow(row), mapping, columns,
                        write, context.identityMap, context.lookups);
                if (outcome.settled()) {
                    resolved++;
                } else {
                    stillFailing++;
                }
                apply(record, events, outcome.destinationKey(), outcome);
            }

            context.identityMap.flush();
            failedRecordRepository.saveAll(records);
            eventRepository.saveAll(events);
            return new Pass(resolved, stillFailing);
        }));
    }

    /** Moves the record to where this attempt leaves it, and writes the history row for it. */
    private void apply(MigrationFailedRecord record, List<MigrationRecordEvent> events,
                       String destinationKey, RowWriter.Outcome outcome) {
        record.setRetryCount(record.getRetryCount() + 1);
        record.setLastRetryAt(LocalDateTime.now());

        if (outcome.settled()) {
            record.setStatus(FailedRecordStatus.RESOLVED);
            record.setResolvedAt(LocalDateTime.now());
            record.setDestinationKey(destinationKey);
            // The error is deliberately left as it was. "What went wrong" is still the interesting
            // thing about a record that took three attempts, and blanking it on success would erase
            // the reason anybody ever looked at it.
            events.add(event(record, RecordEventType.RESOLVED,
                    destinationKey == null
                            ? "Written to " + record.getDestinationTable() + "."
                            : "Written to " + record.getDestinationTable()
                                    + " with key " + destinationKey + "."));
            return;
        }

        // Stays OPEN rather than moving to a failed-again state. It is exactly as retryable as it
        // was a moment ago, and a status that only means "we tried" would split the queue in two
        // for no decision anybody makes differently.
        record.setStatus(FailedRecordStatus.OPEN);
        record.setErrorCategory(outcome.errorCategory());
        record.setErrorMessage(outcome.errorMessage());
        record.setErrorCode(outcome.errorCode());
        record.setFailureKind(outcome.errorCategory() == MigrationErrorCategory.RELATIONSHIP
                ? FailureKind.DEPENDENCY : FailureKind.PRIMARY);
        events.add(event(record, RecordEventType.RETRIED,
                "Attempt " + record.getRetryCount() + " failed: " + outcome.errorMessage()));
    }

    /** Records that can never be retried as things stand; the reason replaces their error. */
    private int markUnretryable(List<MigrationFailedRecord> records, String reason) {
        List<MigrationRecordEvent> events = new ArrayList<>();
        for (MigrationFailedRecord record : records) {
            record.setErrorCategory(MigrationErrorCategory.SCHEMA);
            record.setErrorMessage(reason);
            record.setLastRetryAt(LocalDateTime.now());
            events.add(event(record, RecordEventType.RETRIED, reason));
        }
        failedRecordRepository.saveAll(records);
        eventRepository.saveAll(events);
        return records.size();
    }

    private MigrationRecordEvent event(MigrationFailedRecord record, RecordEventType type,
                                       String detail) {
        return MigrationRecordEvent.builder()
                .failedRecordId(record.getId())
                .runId(record.getRunId())
                .eventType(type)
                .detail(detail)
                .build();
    }

    private RetryOutcomeRes outcome(Long runId, Pass first, Pass second, int dependantsTried,
                                    int dependenciesRequeued) {
        return RetryOutcomeRes.builder()
                .attempted(first.attempted() + dependantsTried)
                .resolved(first.resolved() + second.resolved())
                .stillFailing(first.stillFailing() + second.stillFailing())
                .dependenciesRequeued(dependenciesRequeued)
                .remaining(failedRecordRepository.countRetryable(runId, ""))
                .build();
    }

    /**
     * The corrected payload if there is one, the original otherwise.
     *
     * <p>The whole of a correction is here: nothing else in the retry knows or cares whether a
     * person has been at the row. That is what keeps the guarantee simple - the mapping runs over
     * whatever the source row says, and correcting it only changes what it says.</p>
     */
    private Map<String, Object> payloadOf(MigrationFailedRecord record) {
        String json = record.getCorrectedPayload() != null
                ? record.getCorrectedPayload() : record.getSourcePayload();
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {
            });
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            log.warn("Failed record {} has an unreadable payload: {}", record.getId(),
                    e.getMessage());
            return null;
        }
    }

    private MigrationRun requireRetryableRun(Long projectId, Long runId) {
        MigrationRun run = runRepository.findById(runId)
                .filter(candidate -> candidate.getProjectId().equals(projectId))
                .orElseThrow(() -> new BadRequestException("Migration run not found."));
        if (!run.getStatus().isTerminal()) {
            throw new BadRequestException("This run is " + run.getStatus().getLabel().toLowerCase()
                    + ". Records can be retried once it has finished.");
        }
        return run;
    }

    /**
     * The sessions a retry holds open across its two passes.
     *
     * <p>One identity map and one lookup cache for the whole retry, not one per pass: the second
     * pass exists precisely to see keys the first pass wrote, and a fresh session would re-read them
     * from the database row by row having just been told about them.</p>
     */
    private final class Context implements AutoCloseable {

        private final MigrationRun run;
        private final PreflightService.Resolved resolved;
        private final IdentityMapService.Session identityMap;
        private final LookupResolver.Session lookups;

        private Context(PreflightService.Resolved resolved, MigrationRun run) {
            this.run = run;
            this.resolved = resolved;
            this.identityMap = identityMapService.open(run.getId(), run.getResumedFromRunId());
            this.lookups = lookupResolver.open(resolved.destination());
        }

        private TableMappingRes mapping(Long tableMappingId) {
            return resolved.includedTables().stream()
                    .filter(table -> table.getId().equals(tableMappingId))
                    .findFirst()
                    .orElse(null);
        }

        /**
         * A table's first-pass columns.
         *
         * <p>Deferred columns are left out for the same reason the engine leaves them out: they are
         * written null now and filled once every row exists. A retry writes one row into a
         * destination whose other rows are long since written, so its deferred columns stay null -
         * which is a real limitation, and is why {@code RELATIONSHIPS.md} recommends deferring only
         * where a cycle forces it.</p>
         */
        private List<ColumnMappingRes> columns(TableMappingRes mapping) {
            return resolved.columnsByTable().getOrDefault(mapping.getId(), List.of()).stream()
                    .filter(ColumnMappingRes::isIncluded)
                    .filter(column -> column.getResolvePhase() != ResolvePhase.DEFERRED)
                    .sorted(java.util.Comparator.comparingInt(ColumnMappingRes::getOrdinalPosition))
                    .toList();
        }

        @Override
        public void close() {
            // The sessions hold caches rather than connections - the pooled datasource owns those -
            // so there is nothing to release beyond letting them go.
        }
    }
}
