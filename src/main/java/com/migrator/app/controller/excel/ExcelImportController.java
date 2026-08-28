package com.migrator.app.controller.excel;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.security.permission.RequiresPermission;
import com.migrator.app.dto.req.excel.SheetHeaderReq;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.service.excel.ExcelImportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Excel → PostgreSQL import, the upload half (Project_Requirement.md §7).
 *
 * <p>There is no "run an Excel migration" endpoint here, and that absence is the design. A workbook
 * is a <em>source kind</em> on an ordinary migration profile, so once it is uploaded everything else
 * - table mapping, column mapping, transformations, validation, dry run, execution, failed records -
 * is the machinery that already exists, reached through the endpoints that already exist. Adding a
 * parallel set here is what the platform review's §8 warns against, and it would end as a second
 * migration system beside the first.</p>
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.ExcelImport.EXCEL_URL)
public class ExcelImportController extends BaseController {

    private final ExcelImportService excelImportService;

    /** §7 "Upload Excel". Stores the file, then parses it to learn what sheets it holds. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermission(module = ModuleCode.EXCEL_IMPORT, action = PermissionAction.CREATE, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> upload(@PathVariable Long projectId,
                                                  @RequestPart("file") MultipartFile file) {
        return ResponseEntity.ok(
                successResponse(
                        excelImportService.upload(projectId, file),
                        Message.SAVE, "Workbook"));
    }

    @GetMapping
    @RequiresPermission(module = ModuleCode.EXCEL_IMPORT, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> list(@PathVariable Long projectId) {
        return ResponseEntity.ok(
                successResponse(
                        excelImportService.list(projectId),
                        Message.SUCCESS, "Workbooks fetched"));
    }

    /** §7 "Select Sheet" — the workbook with every sheet and the columns each one yields. */
    @GetMapping(ApiConstants.ExcelImport.SOURCE)
    @RequiresPermission(module = ModuleCode.EXCEL_IMPORT, action = PermissionAction.VIEW, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> get(@PathVariable Long projectId,
                                               @PathVariable Long sourceId) {
        return ResponseEntity.ok(
                successResponse(
                        excelImportService.get(projectId, sourceId),
                        Message.SUCCESS, "Workbook fetched"));
    }

    /**
     * §7 "Preview Data" — the first rows of one sheet, read exactly as a run would read them.
     *
     * <p>UPDATE rather than VIEW, because choosing a different header row re-indexes the sheet and
     * that has to stick: the preview is where somebody discovers the header is on row three, and a
     * correction that evaporated would leave them mapping against the wrong column names.</p>
     */
    @PostMapping(ApiConstants.ExcelImport.PREVIEW)
    @RequiresPermission(module = ModuleCode.EXCEL_IMPORT, action = PermissionAction.UPDATE, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> preview(@PathVariable Long projectId,
                                                   @PathVariable Long sourceId,
                                                   @PathVariable String sheetName,
                                                   @Valid @RequestBody GlobalApiReq<SheetHeaderReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        excelImportService.preview(projectId, sourceId, sheetName,
                                request.getData()),
                        Message.SUCCESS, "Preview ready"));
    }

    /** Removes the workbook and its stored file. Refused while a profile still reads from it. */
    @DeleteMapping(ApiConstants.ExcelImport.SOURCE)
    @RequiresPermission(module = ModuleCode.EXCEL_IMPORT, action = PermissionAction.DELETE, project = "#projectId")
    public ResponseEntity<GlobalApiRes<?>> delete(@PathVariable Long projectId,
                                                  @PathVariable Long sourceId) {
        return ResponseEntity.ok(
                successResponse(
                        excelImportService.delete(projectId, sourceId),
                        Message.DELETED, "Workbook"));
    }
}
