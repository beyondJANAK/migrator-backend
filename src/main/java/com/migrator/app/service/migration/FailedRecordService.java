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
import com.migrator.app.core.utils.common.NullAwareBeanUtils;
import com.migrator.app.core.utils.handler.PaginatedResHandler;
import com.migrator.app.dto.req.migration.CorrectRecordReq;
import com.migrator.app.dto.req.migration.FailedRecordFilterReq;
import com.migrator.app.dto.req.migration.RecordSelectionReq;
import com.migrator.app.dto.res.migration.CorrectionImportRes;
import com.migrator.app.dto.res.migration.FailedQueueSummaryRes;
import com.migrator.app.dto.res.migration.FailedRecordRes;
import com.migrator.app.dto.res.migration.RunFailureSummaryRes;
import com.migrator.app.entity.migration.MigrationFailedRecord;
import com.migrator.app.entity.migration.MigrationRecordEvent;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.enums.migration.FailedRecordStatus;
import com.migrator.app.enums.migration.FailureKind;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import com.migrator.app.enums.migration.RecordEventType;
import com.migrator.app.mapper.migration.MigrationFailedRecordMapper;
import com.migrator.app.repo.migration.MigrationFailedRecordRepository;
import com.migrator.app.repo.migration.MigrationRecordEventRepository;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.service.access.ProjectAccess;
import com.migrator.app.service.access.RunAccess;
import com.migrator.app.service.profile.ProfileService;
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

@Slf4j
@Service
@RequiredArgsConstructor
public class FailedRecordService {

    private final NullAwareBeanUtils nullAwareBeanUtils;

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
    private final RunAccess runAccess;
    private final MigrationFailedRecordRepository failedRecordRepository;
    private final MigrationRecordEventRepository eventRepository;
    private final MigrationFailedRecordMapper failedRecordMapper;
    private final ProfileService profileService;
    private final ObjectMapper objectMapper;
    private final String className = this.getClass().getName();

    public PaginatedRes<FailedRecordRes> list(Long projectId, Long runId,
                                              FailedRecordFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        requireRun(projectId, runId);
        return PaginatedResHandler.getPaginatedData(
                failedRecordMapper.getRecords(
                        runId, req.getStatus(), req.getFailureKind(), req.getErrorCategory(), req.getDestinationTable(), req.getSearchValue(), req.getPagination()
                )
        );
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
        res.setEvents(failedRecordMapper.getRecordEvents(recordId));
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
            topFailures.add(new RunFailureSummaryRes(
                    row[0] == null ? null
                            : MigrationErrorCategory.valueOf(String.valueOf(row[0])),
                    row[1] == null ? null : String.valueOf(row[1]),
                    row[2] == null ? null : String.valueOf(row[2]),
                    ((Number) row[3]).longValue()));
        }
        return new FailedQueueSummaryRes(
                counts.getOrDefault(FailedRecordStatus.OPEN.name(), 0L),
                counts.getOrDefault(FailedRecordStatus.RESOLVED.name(), 0L),
                counts.getOrDefault(FailedRecordStatus.DISCARDED.name(), 0L),
                failedRecordRepository.countRetryable(runId, FailureKind.DEPENDENCY.name()),
                failedRecordRepository.findTables(runId),
                topFailures
        );
    }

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

        eventRepository.save(
                MigrationRecordEvent.builder()
                        .failedRecordId(recordId)
                        .runId(runId)
                        .eventType(RecordEventType.CORRECTED)
                        .detail(detail(req.getNote(), req.getValues()))
                        .payload(json)
                        .build()
        );

        return get(projectId, runId, recordId);
    }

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
            events.add(
                    MigrationRecordEvent.builder()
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

    public byte[] export(Long projectId, Long runId, FailedRecordFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        requireRun(projectId, runId);

        List<MigrationFailedRecord> records = failedRecordRepository.findForExport(
                runId, req.getStatus(), req.getFailureKind(), req.getErrorCategory(), req.getDestinationTable(), MAX_EXPORT_ROWS
        );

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
                events.add(
                        MigrationRecordEvent.builder()
                                .failedRecordId(record.getId())
                                .runId(runId)
                                .eventType(RecordEventType.IMPORTED)
                                .detail("Corrected from " + file.getOriginalFilename()
                                        + ", sheet \"" + sheet.name() + "\" row " + rowNumber + ".")
                                .payload(json)
                                .build()
                );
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

    private List<MigrationFailedRecord> selected(Long runId, RecordSelectionReq req) {
        if (req.getRecordIds() == null || req.getRecordIds().isEmpty()) {
            return failedRecordRepository.findByRun(runId,
                    FailedRecordRetryService.MAX_RETRY_PER_REQUEST);
        }
        return failedRecordRepository.findByIds(req.getRecordIds(), runId);
    }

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
        FailedRecordRes mappedFailedRecordRes = nullAwareBeanUtils.copy(record, FailedRecordRes::new);
        mappedFailedRecordRes.setCorrected(record.getCorrectedPayload() != null);
        mappedFailedRecordRes.setFailedAt(record.getCreatedDate());
        return mappedFailedRecordRes;
    }
}
