package com.migrator.app.service.migration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.res.PaginatedRes;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.ExcelUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.handler.PaginatedResHandler;
import com.migrator.app.dto.req.migration.CorrectRecordReq;
import com.migrator.app.dto.req.migration.FailedRecordFilterReq;
import com.migrator.app.dto.req.migration.RecordSelectionReq;
import com.migrator.app.dto.res.migration.CorrectionImportRes;
import com.migrator.app.dto.res.migration.FailedQueueSummaryRes;
import com.migrator.app.dto.res.migration.FailedRecordRes;
import com.migrator.app.dto.res.migration.RecordEventRes;
import com.migrator.app.dto.res.migration.RunFailureSummaryRes;
import com.migrator.app.entity.migration.MigrationFailedRecord;
import com.migrator.app.entity.migration.MigrationRecordEvent;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.enums.migration.FailedRecordStatus;
import com.migrator.app.enums.migration.FailureKind;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import com.migrator.app.enums.migration.RecordEventType;
import com.migrator.app.mapper.migration.MigrationFailedRecordMapper;
import com.migrator.app.repo.account.UserRepository;
import com.migrator.app.repo.migration.MigrationFailedRecordRepository;
import com.migrator.app.repo.migration.MigrationRecordEventRepository;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.service.profile.ProfileService;
import com.migrator.app.service.access.ProjectAccess;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The failed-record queue (Project_Requirement.md §16).
 *
 * <p>Reading it, correcting it, discarding from it, and moving it in and out of a spreadsheet.
 * Retrying is {@link FailedRecordRetryService}, which is a different thing: everything here is
 * bookkeeping on this platform's own tables, while a retry writes to somebody's database.</p>
 *
 * <p>Two rules hold throughout and are worth stating once. <b>The source database is never
 * written to</b> - a correction lives on the failed record, and the retry reads it in preference to
 * the original. And <b>nothing is ever deleted</b>: a discarded record keeps its payload, its error
 * and its history, because "we decided not to migrate these four hundred rows" is a fact somebody
 * will need to produce evidence for long after everyone has forgotten deciding it.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FailedRecordService {

    /** The failure kinds the header names. The full breakdown is the list itself. */
    private static final int TOP_FAILURE_LIMIT = 10;

    /** How many records one export writes. Beyond this, filter it down first. */
    private static final int MAX_EXPORT_ROWS = 20_000;

    /** Problems named individually in an import result before it stops listing them. */
    private static final int MAX_REPORTED_PROBLEMS = 20;

    /**
     * Metadata columns in an exported sheet. Prefixed so they cannot collide with a source column
     * of the same name - {@code id} in particular is both the commonest column name there is and the
     * one the import matches on, and a sheet where those were the same column would be unfixable.
     */
    private static final String META_PREFIX = "#";
    private static final String COLUMN_ID = META_PREFIX + "id";
    private static final String COLUMN_REFERENCE = META_PREFIX + "source_key";
    private static final String COLUMN_STATUS = META_PREFIX + "status";
    private static final String COLUMN_ERROR = META_PREFIX + "error";
    private static final String COLUMN_CATEGORY = META_PREFIX + "category";
    private static final String COLUMN_RETRIES = META_PREFIX + "retries";

    private final MigrationRunRepository runRepository;
    private final ProjectAccess projectAccess;
    private final com.migrator.app.service.access.RunAccess runAccess;
    private final MigrationFailedRecordRepository failedRecordRepository;
    private final MigrationRecordEventRepository eventRepository;
    private final MigrationFailedRecordMapper failedRecordMapper;
    private final UserRepository userRepository;
    private final ProfileService profileService;
    private final ObjectMapper objectMapper;
    private final String className = this.getClass().getName();

    // --- reading ---------------------------------------------------------------------------------

    public PaginatedRes<FailedRecordRes> list(Long projectId, Long runId,
                                              FailedRecordFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        requireRun(projectId, runId);
        return PaginatedResHandler.getPaginatedData(failedRecordMapper.getRecords(
                runId,
                req.getStatus() == null ? "" : req.getStatus().name(),
                req.getFailureKind() == null ? "" : req.getFailureKind().name(),
                req.getErrorCategory() == null ? "" : req.getErrorCategory().name(),
                req.getDestinationTable() == null ? "" : req.getDestinationTable(),
                req.getSearchValue(),
                req.getPagination()));
    }

    /** One record with its payloads and its whole history - the detail panel's single read. */
    public FailedRecordRes get(Long projectId, Long runId, Long recordId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        requireRun(projectId, runId);
        MigrationFailedRecord record = requireRecord(runId, recordId);

        FailedRecordRes res = toRes(record);
        res.setSourcePayload(record.getSourcePayload());
        res.setCorrectedPayload(record.getCorrectedPayload());
        res.setTransformedPayload(record.getTransformedPayload());
        res.setEvents(events(recordId));
        return res;
    }

    public FailedQueueSummaryRes summary(Long projectId, Long runId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        requireRun(projectId, runId);

        Map<String, Long> counts = new HashMap<>();
        for (Object[] row : failedRecordRepository.countByStatus(runId)) {
            counts.put(String.valueOf(row[0]), ((Number) row[1]).longValue());
        }
        List<RunFailureSummaryRes> topFailures = new ArrayList<>();
        for (Object[] row : failedRecordRepository.summariseByRun(runId, TOP_FAILURE_LIMIT)) {
            topFailures.add(RunFailureSummaryRes.builder()
                    .category(row[0] == null ? null
                            : MigrationErrorCategory.valueOf(String.valueOf(row[0])))
                    .columnName(row[1] == null ? null : String.valueOf(row[1]))
                    .message(row[2] == null ? null : String.valueOf(row[2]))
                    .occurrences(((Number) row[3]).longValue())
                    .build());
        }
        return FailedQueueSummaryRes.builder()
                .open(counts.getOrDefault(FailedRecordStatus.OPEN.name(), 0L))
                .resolved(counts.getOrDefault(FailedRecordStatus.RESOLVED.name(), 0L))
                .discarded(counts.getOrDefault(FailedRecordStatus.DISCARDED.name(), 0L))
                .blockedByDependency(
                        failedRecordRepository.countRetryable(runId, FailureKind.DEPENDENCY.name()))
                .tables(failedRecordRepository.findTables(runId))
                .topFailures(topFailures)
                .build();
    }

    // --- correcting ------------------------------------------------------------------------------

    /**
     * Edits one record's source payload.
     *
     * <p>Merged over what is stored rather than replacing it, so a screen that failed to render one
     * field cannot silently erase it. The result is written to {@code correctedPayload} and the
     * original is left exactly as it was - a correction that made things worse has to remain
     * visible, or the history is only the flattering half.</p>
     */
    @Transactional
    public FailedRecordRes correct(Long projectId, Long runId, Long recordId, CorrectRecordReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        requireRun(projectId, runId);
        MigrationFailedRecord record = requireRecord(runId, recordId);
        if (record.getStatus() != FailedRecordStatus.OPEN) {
            throw new BadRequestException("This record is "
                    + record.getStatus().getLabel().toLowerCase()
                    + " and is no longer waiting to be migrated.");
        }

        Map<String, Object> payload = payloadOf(record);
        if (payload == null) {
            throw new BadRequestException("This record has no readable payload, so there is nothing "
                    + "to correct.");
        }
        Set<String> unknown = new LinkedHashSet<>(req.getValues().keySet());
        unknown.removeAll(payload.keySet());
        if (!unknown.isEmpty()) {
            // A typo in a column name would otherwise be stored, retried, and fail on something
            // that looks unrelated - the mapping would simply not find the column it wanted.
            throw new BadRequestException("The source row has no column called "
                    + String.join(", ", unknown) + ".");
        }
        payload.putAll(req.getValues());

        String json = toJson(payload);
        record.setCorrectedPayload(json);
        record.setCorrectedAt(LocalDateTime.now());
        failedRecordRepository.save(record);

        eventRepository.save(MigrationRecordEvent.builder()
                .failedRecordId(recordId)
                .runId(runId)
                .eventType(RecordEventType.CORRECTED)
                .detail(detail(req.getNote(), req.getValues()))
                .payload(json)
                .build());

        return get(projectId, runId, recordId);
    }

    /**
     * §16 "Skip" - records deliberately abandoned.
     *
     * <p>Kept rather than deleted, with the reason attached. A queue that empties because somebody
     * discarded four hundred rows must be able to say so afterwards; one that empties because the
     * rows vanished cannot be told from one that succeeded.</p>
     */
    @Transactional
    public int discard(Long projectId, Long runId, RecordSelectionReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        requireRun(projectId, runId);
        if (req.getReason() == null || req.getReason().isBlank()) {
            throw new BadRequestException("Say why these records are being discarded.");
        }
        List<MigrationFailedRecord> records = selected(runId, req);
        List<MigrationRecordEvent> events = new ArrayList<>();
        for (MigrationFailedRecord record : records) {
            if (record.getStatus() != FailedRecordStatus.OPEN) {
                continue;
            }
            record.setStatus(FailedRecordStatus.DISCARDED);
            record.setDiscardReason(req.getReason());
            events.add(MigrationRecordEvent.builder()
                    .failedRecordId(record.getId())
                    .runId(runId)
                    .eventType(RecordEventType.DISCARDED)
                    .detail(req.getReason())
                    .build());
        }
        failedRecordRepository.saveAll(records);
        eventRepository.saveAll(events);
        return events.size();
    }

    /** Brings discarded records back into the queue - discarding is a decision, not a deletion. */
    @Transactional
    public int reopen(Long projectId, Long runId, RecordSelectionReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        requireRun(projectId, runId);
        List<MigrationFailedRecord> records = selected(runId, req);
        List<MigrationRecordEvent> events = new ArrayList<>();
        for (MigrationFailedRecord record : records) {
            if (record.getStatus() != FailedRecordStatus.DISCARDED) {
                continue;
            }
            record.setStatus(FailedRecordStatus.OPEN);
            record.setDiscardReason(null);
            events.add(MigrationRecordEvent.builder()
                    .failedRecordId(record.getId())
                    .runId(runId)
                    .eventType(RecordEventType.REOPENED)
                    .detail(req.getReason())
                    .build());
        }
        failedRecordRepository.saveAll(records);
        eventRepository.saveAll(events);
        return events.size();
    }

    // --- the spreadsheet round trip --------------------------------------------------------------

    /**
     * §16 - the queue as a spreadsheet, one sheet per destination table.
     *
     * <p>Per table because the payload columns differ per table, and a single sheet holding the
     * union of every table's columns would be mostly blank and impossible to edit. Each sheet's
     * columns are the union of what its own records actually carry, so a table whose rows have the
     * same shape - which is nearly all of them - produces a sheet that reads like the source data.
     * </p>
     *
     * <p>The exported file is the file {@link #importCorrections} accepts back. Nothing has to be
     * kept or reformatted; edit the values and upload it.</p>
     */
    public byte[] export(Long projectId, Long runId, FailedRecordFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        requireRun(projectId, runId);

        List<MigrationFailedRecord> records = failedRecordRepository.findForExport(runId,
                req.getStatus() == null ? "" : req.getStatus().name(),
                req.getFailureKind() == null ? "" : req.getFailureKind().name(),
                req.getErrorCategory() == null ? "" : req.getErrorCategory().name(),
                req.getDestinationTable() == null ? "" : req.getDestinationTable(),
                MAX_EXPORT_ROWS);
        if (records.isEmpty()) {
            throw new BadRequestException("No failed records match those filters, so there is "
                    + "nothing to export.");
        }

        Map<String, List<MigrationFailedRecord>> byTable = new LinkedHashMap<>();
        for (MigrationFailedRecord record : records) {
            byTable.computeIfAbsent(record.getDestinationTable(), key -> new ArrayList<>())
                    .add(record);
        }

        List<ExcelUtil.SheetData> sheets = new ArrayList<>();
        for (Map.Entry<String, List<MigrationFailedRecord>> group : byTable.entrySet()) {
            List<Map<String, Object>> payloads = new ArrayList<>();
            Set<String> columns = new LinkedHashSet<>();
            for (MigrationFailedRecord record : group.getValue()) {
                Map<String, Object> payload = payloadOf(record);
                payloads.add(payload == null ? new LinkedHashMap<>() : payload);
                if (payload != null) {
                    columns.addAll(payload.keySet());
                }
            }

            List<String> headers = new ArrayList<>(List.of(COLUMN_ID, COLUMN_REFERENCE,
                    COLUMN_STATUS, COLUMN_CATEGORY, COLUMN_ERROR, COLUMN_RETRIES));
            headers.addAll(columns);

            List<Map<String, Object>> rows = new ArrayList<>();
            for (int index = 0; index < group.getValue().size(); index++) {
                MigrationFailedRecord record = group.getValue().get(index);
                Map<String, Object> row = new LinkedHashMap<>();
                row.put(COLUMN_ID, record.getId());
                row.put(COLUMN_REFERENCE, record.getSourceReference());
                row.put(COLUMN_STATUS, record.getStatus().name());
                row.put(COLUMN_CATEGORY, record.getErrorCategory() == null
                        ? null : record.getErrorCategory().name());
                row.put(COLUMN_ERROR, record.getErrorMessage());
                row.put(COLUMN_RETRIES, record.getRetryCount());
                row.putAll(payloads.get(index));
                rows.add(row);
            }
            sheets.add(new ExcelUtil.SheetData(group.getKey(), headers, rows));
        }
        return ExcelUtil.write(sheets);
    }

    /**
     * §16 - corrections uploaded in bulk.
     *
     * <p>Matched on {@code #id}, not on the source key. Source keys are not unique across tables and
     * a run can hold two failures for the same key from two different attempts; the record id is the
     * only thing that identifies one row of the queue.</p>
     *
     * <p><b>It does not retry.</b> Importing four thousand corrections and immediately writing them
     * to a production database on the strength of one file upload is not a thing that should happen
     * by accident - the corrections land in the queue, where they can be looked at, and retrying is
     * a separate deliberate act.</p>
     *
     * <p>Rows identical to what is already stored are counted as unchanged rather than corrected.
     * Most of an exported file comes back untouched, and marking every row as corrected would make
     * "who changed this" unanswerable for the three rows that actually were.</p>
     */
    @Transactional
    public CorrectionImportRes importCorrections(Long projectId, Long runId, MultipartFile file) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        requireRun(projectId, runId);
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Choose a spreadsheet to import.");
        }

        List<ExcelUtil.SheetData> sheets;
        try {
            sheets = ExcelUtil.read(file.getInputStream());
        } catch (IOException e) {
            throw new BadRequestException("That file could not be read: " + e.getMessage());
        }

        int rowsRead = 0;
        int corrected = 0;
        int unchanged = 0;
        int notFound = 0;
        int skipped = 0;
        List<String> problems = new ArrayList<>();
        List<MigrationFailedRecord> changed = new ArrayList<>();
        List<MigrationRecordEvent> events = new ArrayList<>();

        for (ExcelUtil.SheetData sheet : sheets) {
            if (!sheet.headers().contains(COLUMN_ID)) {
                problems.add("Sheet \"" + sheet.name() + "\" has no " + COLUMN_ID
                        + " column, so its rows cannot be matched to records.");
                continue;
            }
            int rowNumber = 1;
            for (Map<String, Object> row : sheet.rows()) {
                rowNumber++;
                rowsRead++;
                Long recordId = asId(row.get(COLUMN_ID));
                if (recordId == null) {
                    notFound++;
                    addProblem(problems, sheet.name(), rowNumber, "no usable " + COLUMN_ID);
                    continue;
                }
                MigrationFailedRecord record = failedRecordRepository.findById(recordId)
                        .filter(candidate -> candidate.getRunId().equals(runId))
                        .orElse(null);
                if (record == null) {
                    notFound++;
                    addProblem(problems, sheet.name(), rowNumber,
                            "no record " + recordId + " in this run");
                    continue;
                }
                if (record.getStatus() != FailedRecordStatus.OPEN) {
                    skipped++;
                    continue;
                }
                Map<String, Object> payload = payloadOf(record);
                if (payload == null) {
                    skipped++;
                    addProblem(problems, sheet.name(), rowNumber,
                            "record " + recordId + " has no readable payload");
                    continue;
                }

                Map<String, Object> merged = new LinkedHashMap<>(payload);
                boolean anyChange = false;
                for (String header : sheet.headers()) {
                    if (header.startsWith(META_PREFIX) || !payload.containsKey(header)) {
                        continue;
                    }
                    Object incoming = row.get(header);
                    if (!sameValue(payload.get(header), incoming)) {
                        merged.put(header, incoming);
                        anyChange = true;
                    }
                }
                if (!anyChange) {
                    unchanged++;
                    continue;
                }

                String json = toJson(merged);
                record.setCorrectedPayload(json);
                record.setCorrectedAt(LocalDateTime.now());
                changed.add(record);
                events.add(MigrationRecordEvent.builder()
                        .failedRecordId(record.getId())
                        .runId(runId)
                        .eventType(RecordEventType.IMPORTED)
                        .detail("Corrected from " + file.getOriginalFilename()
                                + ", sheet \"" + sheet.name() + "\" row " + rowNumber + ".")
                        .payload(json)
                        .build());
                corrected++;
            }
        }

        failedRecordRepository.saveAll(changed);
        eventRepository.saveAll(events);
        return CorrectionImportRes.builder()
                .rowsRead(rowsRead)
                .corrected(corrected)
                .unchanged(unchanged)
                .notFound(notFound)
                .skipped(skipped)
                .problems(problems)
                .build();
    }

    // --- internals -------------------------------------------------------------------------------

    /**
     * The records a selection names, or every open one in the run when it names none.
     *
     * <p>The same shape "retry all" uses, so the three bulk actions agree on what "all" means rather
     * than each having its own idea of it.</p>
     */
    private List<MigrationFailedRecord> selected(Long runId, RecordSelectionReq req) {
        if (req.getRecordIds() == null || req.getRecordIds().isEmpty()) {
            return failedRecordRepository.findByRun(runId,
                    FailedRecordRetryService.MAX_RETRY_PER_REQUEST);
        }
        return failedRecordRepository.findByIds(req.getRecordIds(), runId);
    }

    private List<RecordEventRes> events(Long recordId) {
        List<MigrationRecordEvent> events = eventRepository.findByRecord(recordId);
        Map<Long, String> names = new HashMap<>();
        for (MigrationRecordEvent event : events) {
            if (event.getCreatedBy() != null) {
                names.computeIfAbsent(event.getCreatedBy(), id -> userRepository
                        .findInActiveById(id)
                        .map(user -> user.getUsername())
                        .orElse(null));
            }
        }
        return events.stream()
                .map(event -> RecordEventRes.builder()
                        .id(event.getId())
                        .eventType(event.getEventType())
                        .detail(event.getDetail())
                        .payload(event.getPayload())
                        .occurredAt(event.getCreatedDate())
                        .actorName(event.getCreatedBy() == null
                                ? null : names.get(event.getCreatedBy()))
                        .build())
                .toList();
    }

    /**
     * Two values as a spreadsheet round trip leaves them.
     *
     * <p>Compared as text on purpose. Everything coming back from a sheet is a string, while the
     * stored payload holds whatever JSON typed it as, so {@code 1004} and {@code "1004"} are the
     * same value that has been through Excel - and treating them as different would mark every
     * numeric column of an untouched file as corrected.</p>
     */
    private boolean sameValue(Object stored, Object incoming) {
        String left = stored == null ? "" : String.valueOf(stored).strip();
        String right = incoming == null ? "" : String.valueOf(incoming).strip();
        return Objects.equals(left, right);
    }

    private void addProblem(List<String> problems, String sheet, int row, String what) {
        if (problems.size() < MAX_REPORTED_PROBLEMS) {
            problems.add("Sheet \"" + sheet + "\" row " + row + ": " + what + ".");
        }
    }

    private Long asId(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(value).strip());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String detail(String note, Map<String, Object> values) {
        String columns = String.join(", ", values.keySet());
        return note == null || note.isBlank()
                ? "Changed " + columns + "."
                : "Changed " + columns + ". " + note;
    }

    private Map<String, Object> payloadOf(MigrationFailedRecord record) {
        String json = record.getCorrectedPayload() != null
                ? record.getCorrectedPayload() : record.getSourcePayload();
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {
            });
        } catch (JsonProcessingException e) {
            log.warn("Failed record {} has an unreadable payload: {}", record.getId(),
                    e.getMessage());
            return null;
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new BadRequestException("Those values could not be stored: " + e.getMessage());
        }
    }

    /**
     * Loads a run, refusing one from another project.
     *
     * <p>Through {@code requireProfile} as well, exactly as the run service does: being able to see
     * a project is not the same as being able to read the rows that failed to reach its production
     * database, and a failed record carries the row itself.</p>
     */
    private MigrationRun requireRun(Long projectId, Long runId) {
        runAccess.require(projectId, runId);
        projectAccess.assertCanAccess(projectId);
        MigrationRun run = EntityLookupUtil.findByIdOrThrow(runRepository, runId, "Migration run");
        if (!run.getProjectId().equals(projectId)) {
            throw new ResourceNotFoundException("Migration run not found.");
        }
        profileService.requireProfile(projectId, run.getProfileId());
        return run;
    }

    private MigrationFailedRecord requireRecord(Long runId, Long recordId) {
        return failedRecordRepository.findById(recordId)
                .filter(record -> record.getRunId().equals(runId))
                .orElseThrow(() -> new ResourceNotFoundException("Failed record not found."));
    }

    private FailedRecordRes toRes(MigrationFailedRecord record) {
        return FailedRecordRes.builder()
                .id(record.getId())
                .runId(record.getRunId())
                .tableMappingId(record.getTableMappingId())
                .sourceTable(record.getSourceTable())
                .destinationTable(record.getDestinationTable())
                .sourceReference(record.getSourceReference())
                .errorCategory(record.getErrorCategory())
                .errorColumn(record.getErrorColumn())
                .errorMessage(record.getErrorMessage())
                .errorCode(record.getErrorCode())
                .failureKind(record.getFailureKind())
                .status(record.getStatus())
                .retryCount(record.getRetryCount())
                .corrected(record.getCorrectedPayload() != null)
                .lastRetryAt(record.getLastRetryAt())
                .resolvedAt(record.getResolvedAt())
                .destinationKey(record.getDestinationKey())
                .discardReason(record.getDiscardReason())
                .failedAt(record.getCreatedDate())
                .build();
    }
}
