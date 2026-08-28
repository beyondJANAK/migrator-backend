package com.migrator.app.dto.res.excel;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

/** An uploaded workbook (Project_Requirement.md §7). */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ExcelSourceRes {

    private Long id;

    private Long projectId;

    private String fileName;

    private long sizeBytes;

    private String extension;

    private int sheetCount;

    /** Why it could not be read, when it could not be. Null on a healthy workbook. */
    private String parseError;

    private LocalDateTime uploadedAt;

    private String uploadedByName;

    /** How many profiles read from it — what stops it being deleted out from under a run. */
    private long usedByProfiles;

    /** Present on the detail read, absent from the list. */
    private List<ExcelSheetRes> sheets;
}
