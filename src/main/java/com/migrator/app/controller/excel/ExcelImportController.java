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

@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.ExcelImport.EXCEL_URL)
public class ExcelImportController extends BaseController {

    private final ExcelImportService excelImportService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermission(module = ModuleCode.EXCEL_IMPORT, action = PermissionAction.CREATE)
    public ResponseEntity<GlobalApiRes<?>> upload(@PathVariable Long projectId, @RequestPart("file") MultipartFile file) {
        return ResponseEntity.ok(
                successResponse(
                        excelImportService.upload(projectId, file),
                        Message.SAVE, "Workbook"));
    }

    @GetMapping
    @RequiresPermission(module = ModuleCode.EXCEL_IMPORT, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> list(@PathVariable Long projectId) {
        return ResponseEntity.ok(
                successResponse(
                        excelImportService.list(projectId),
                        Message.SUCCESS, "Workbooks fetched"));
    }

    @GetMapping(ApiConstants.ExcelImport.SOURCE)
    @RequiresPermission(module = ModuleCode.EXCEL_IMPORT, action = PermissionAction.VIEW)
    public ResponseEntity<GlobalApiRes<?>> get(@PathVariable Long projectId, @PathVariable Long sourceId) {
        return ResponseEntity.ok(
                successResponse(
                        excelImportService.get(projectId, sourceId),
                        Message.SUCCESS, "Workbook fetched"));
    }

    @PostMapping(ApiConstants.ExcelImport.PREVIEW)
    @RequiresPermission(module = ModuleCode.EXCEL_IMPORT, action = PermissionAction.UPDATE)
    public ResponseEntity<GlobalApiRes<?>> preview(@PathVariable Long projectId, @PathVariable Long sourceId, @PathVariable String sheetName, @Valid @RequestBody GlobalApiReq<SheetHeaderReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        excelImportService.preview(projectId, sourceId, sheetName, request.getData()),
                        Message.SUCCESS, "Preview ready"));
    }

    /** Removes the workbook and its stored file. Refused while a profile still reads from it. */
    @DeleteMapping(ApiConstants.ExcelImport.SOURCE)
    @RequiresPermission(module = ModuleCode.EXCEL_IMPORT, action = PermissionAction.DELETE)
    public ResponseEntity<GlobalApiRes<?>> delete(@PathVariable Long projectId, @PathVariable Long sourceId) {
        return ResponseEntity.ok(
                successResponse(
                        excelImportService.delete(projectId, sourceId),
                        Message.DELETED, "Workbook"));
    }
}
