package com.migrator.app.service.excel;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.storage.MinioService;
import com.migrator.app.core.storage.StorageBuckets;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.ExcelUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.dto.req.excel.SheetHeaderReq;
import com.migrator.app.dto.res.excel.ExcelSheetRes;
import com.migrator.app.dto.res.excel.ExcelSourceRes;
import com.migrator.app.dto.res.excel.SheetPreviewRes;
import com.migrator.app.entity.excel.ExcelSheet;
import com.migrator.app.entity.excel.ExcelSource;
import com.migrator.app.repo.account.UserRepository;
import com.migrator.app.repo.excel.ExcelSheetRepository;
import com.migrator.app.repo.excel.ExcelSourceRepository;
import com.migrator.app.repo.project.ProjectRepository;
import com.migrator.app.service.migration.source.ExcelSheets;
import com.migrator.app.service.access.ProjectAccess;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Uploading and inspecting workbooks (Project_Requirement.md §7).
 *
 * <p>The front half of §7's workflow - upload, select sheet, preview - and nothing more. "Select
 * destination table", "column mapping" and "save import profile" are not reimplemented here: a
 * workbook becomes a source kind on an ordinary migration profile, so the mapping wizard, the
 * transformations, the validation and the reuse that already exist apply to it unchanged. That is
 * the platform review's §8 in practice, and it is why this class is as small as it is.</p>
 *
 * <p>The file goes to MinIO and the facts a mapping editor needs - sheet names, column names, row
 * counts - are extracted once, here, and stored. Everything downstream then builds a mapping without
 * touching object storage.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExcelImportService {

    private static final Set<String> ALLOWED = Set.of("xlsx", "xls");

    private final ExcelSourceRepository sourceRepository;
    private final ProjectAccess projectAccess;
    private final ExcelSheetRepository sheetRepository;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final MinioService minioService;
    private final WorkbookReader workbookReader;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    /**
     * §7 "Upload Excel" - stores the file, then parses it to learn what is in it.
     *
     * <p>Stored first, parsed second, and the parse failure is recorded rather than thrown. A file
     * that uploaded fine and could not be read is a real state - a corrupt workbook, a {@code .xlsx}
     * that is really a CSV - and losing the upload because of it means the user cannot even see what
     * they sent. The row carries the reason and preflight refuses to run against it.</p>
     */
    @Transactional
    public ExcelSourceRes upload(Long projectId, MultipartFile file) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");

        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Choose a spreadsheet to upload.");
        }
        String extension = extensionOf(file.getOriginalFilename());
        if (!ALLOWED.contains(extension)) {
            throw new BadRequestException("Only .xlsx and .xls files can be imported; this is "
                    + (extension.isEmpty() ? "not recognised" : "." + extension) + ".");
        }
        if (file.getSize() > WorkbookReader.MAX_UPLOAD_BYTES) {
            throw new BadRequestException("That file is "
                    + (file.getSize() / (1024 * 1024)) + "MB. The limit is "
                    + (WorkbookReader.MAX_UPLOAD_BYTES / (1024 * 1024))
                    + "MB, because a workbook has to be held in memory whole to be read.");
        }

        // Generated, never derived from the file name: two people uploading customers.xlsx must not
        // overwrite each other, and a user-supplied name can contain a path separator.
        String objectKey = projectId + "/" + UUID.randomUUID() + "." + extension;
        try {
            minioService.upload(StorageBuckets.EXCEL_IMPORTS, objectKey, file.getInputStream(),
                    file.getSize(), file.getContentType());
        } catch (IOException e) {
            throw new BadRequestException("That file could not be stored: " + e.getMessage());
        }

        ExcelSource source = sourceRepository.save(ExcelSource.builder()
                .projectId(projectId)
                .fileName(file.getOriginalFilename())
                .objectKey(objectKey)
                .sizeBytes(file.getSize())
                .extension(extension)
                .build());

        try {
            source.setSheetCount(indexSheets(source, 0));
        } catch (RuntimeException e) {
            source.setParseError(rootMessage(e));
            log.warn("Uploaded workbook {} could not be parsed: {}", source.getId(), e.getMessage());
        }
        sourceRepository.save(source);
        return get(projectId, source.getId());
    }

    public List<ExcelSourceRes> list(Long projectId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");
        return sourceRepository.findByProject(projectId).stream().map(this::toRes).toList();
    }

    /** §7 "Select Sheet" - the workbook with every sheet and its columns. */
    public ExcelSourceRes get(Long projectId, Long sourceId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        ExcelSource source = require(projectId, sourceId);
        ExcelSourceRes res = toRes(source);
        res.setSheets(sheetRepository.findBySource(sourceId).stream().map(this::toRes).toList());
        return res;
    }

    /**
     * §7 "Preview Data" - the first rows of one sheet, read exactly as a run would read them.
     *
     * <p>Changing {@code headerRow} re-indexes the sheet as a side effect, and that is intended: the
     * preview is where somebody discovers the header is on row three, and the correction has to
     * stick or the mapping they build next is against the wrong column names.</p>
     */
    @Transactional
    public SheetPreviewRes preview(Long projectId, Long sourceId, String sheetName,
                                   SheetHeaderReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        ExcelSource source = require(projectId, sourceId);
        if (source.getParseError() != null) {
            throw new BadRequestException(source.getFileName() + " could not be read: "
                    + source.getParseError());
        }

        ExcelSheet sheet = sheetRepository.findBySourceAndName(sourceId, sheetName)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "\"" + sheetName + "\" is not a sheet in " + source.getFileName() + "."));

        if (sheet.getHeaderRow() != req.getHeaderRow()) {
            workbookReader.forget(source);
            indexSheet(source, sheet, req.getHeaderRow());
        }

        ExcelUtil.SheetData data =
                workbookReader.sheet(source, sheet.getSheetName(), sheet.getHeaderRow());
        List<String> columns = usableColumns(data.headers());
        List<java.util.Map<String, Object>> rows = new ArrayList<>();
        for (int index = 0; index < Math.min(req.getRows(), data.rows().size()); index++) {
            rows.add(data.rows().get(index));
        }

        return SheetPreviewRes.builder()
                .sheetName(sheet.getSheetName())
                .headerRow(sheet.getHeaderRow())
                .columns(columns)
                .rows(rows)
                .totalRows(data.rows().size())
                .skippedRows(sheet.getHeaderRow())
                .build();
    }

    /**
     * Removes an uploaded workbook and its stored file.
     *
     * <p>Refused while a profile still reads from it. Deleting it would leave that profile pointing
     * at nothing, and the failure would surface as a blocked preflight on somebody else's screen
     * rather than here, where it can be explained.</p>
     */
    @Transactional
    public Boolean delete(Long projectId, Long sourceId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        ExcelSource source = require(projectId, sourceId);
        long inUse = sourceRepository.countProfilesUsing(sourceId);
        if (inUse > 0) {
            throw new BadRequestException(source.getFileName() + " is the source for " + inUse
                    + " profile(s). Repoint or delete those first.");
        }
        sheetRepository.deleteBySource(sourceId);
        sourceRepository.deleteById(sourceId);
        workbookReader.forget(source);
        try {
            minioService.delete(StorageBuckets.EXCEL_IMPORTS, source.getObjectKey());
        } catch (RuntimeException e) {
            // The row is gone, which is what the user asked for. An orphaned object in storage is a
            // tidiness problem, not a correctness one, and failing the request would be worse.
            log.warn("Could not remove {} from storage: {}", source.getObjectKey(), e.getMessage());
        }
        return true;
    }

    // --- internals -------------------------------------------------------------------------------

    /** Parses the workbook and records one row per sheet. Returns how many it found. */
    private int indexSheets(ExcelSource source, int headerRow) {
        List<ExcelUtil.SheetData> sheets = workbookReader.sheets(source, headerRow);
        sheetRepository.deleteBySource(source.getId());

        List<ExcelSheet> rows = new ArrayList<>();
        int index = 0;
        for (ExcelUtil.SheetData data : sheets) {
            List<String> columns = usableColumns(data.headers());
            rows.add(ExcelSheet.builder()
                    .excelSourceId(source.getId())
                    .sheetName(data.name())
                    .sheetIndex(index++)
                    .headerRow(headerRow)
                    .columnsJson(ExcelSheets.toJson(columns))
                    .rowCount(data.rows().size())
                    .build());
        }
        sheetRepository.saveAll(rows);
        return rows.size();
    }

    /** Re-reads one sheet with a different header row, leaving the others alone. */
    private void indexSheet(ExcelSource source, ExcelSheet sheet, int headerRow) {
        ExcelUtil.SheetData data = workbookReader.sheet(source, sheet.getSheetName(), headerRow);
        sheet.setHeaderRow(headerRow);
        sheet.setColumnsJson(ExcelSheets.toJson(usableColumns(data.headers())));
        sheet.setRowCount(data.rows().size());
        sheetRepository.save(sheet);
    }

    /**
     * Header cells that can actually name a column.
     *
     * <p>Blanks are dropped, because a trailing empty cell is not a column and a mapping against ""
     * can never resolve. Duplicates are suffixed rather than dropped: two columns both called
     * "Amount" is common in exported reports, and silently keeping one would lose the other's data
     * with no indication that anything had happened.</p>
     */
    private List<String> usableColumns(List<String> headers) {
        List<String> columns = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String header : headers) {
            if (header == null || header.isBlank()) {
                continue;
            }
            String name = header.strip();
            String candidate = name;
            int suffix = 2;
            while (!seen.add(candidate.toLowerCase(Locale.ROOT))) {
                candidate = name + " (" + suffix++ + ")";
            }
            columns.add(candidate);
        }
        return columns;
    }

    private ExcelSource require(Long projectId, Long sourceId) {
        projectAccess.assertCanAccess(projectId);
        ExcelSource source = EntityLookupUtil.findByIdOrThrow(
                sourceRepository, sourceId, "Uploaded workbook");
        if (!source.getProjectId().equals(projectId)) {
            throw new ResourceNotFoundException("Uploaded workbook not found.");
        }
        return source;
    }

    private String extensionOf(String fileName) {
        if (fileName == null) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private ExcelSourceRes toRes(ExcelSource source) {
        return ExcelSourceRes.builder()
                .id(source.getId())
                .projectId(source.getProjectId())
                .fileName(source.getFileName())
                .sizeBytes(source.getSizeBytes())
                .extension(source.getExtension())
                .sheetCount(source.getSheetCount())
                .parseError(source.getParseError())
                .uploadedAt(source.getCreatedDate())
                .uploadedByName(source.getCreatedBy() == null ? null
                        : userRepository.findInActiveById(source.getCreatedBy())
                        .map(user -> user.getUsername()).orElse(null))
                .usedByProfiles(sourceRepository.countProfilesUsing(source.getId()))
                .build();
    }

    private ExcelSheetRes toRes(ExcelSheet sheet) {
        List<String> columns = ExcelSheets.columnsOf(sheet);
        return ExcelSheetRes.builder()
                .id(sheet.getId())
                .sheetName(sheet.getSheetName())
                .sheetIndex(sheet.getSheetIndex())
                .headerRow(sheet.getHeaderRow())
                .columns(columns)
                .rowCount(sheet.getRowCount())
                .headerMissing(columns.isEmpty())
                .build();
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
