package com.migrator.app.dto.res.excel;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/** One sheet of an uploaded workbook (Project_Requirement.md §7, "Select Sheet"). */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ExcelSheetRes {

    private Long id;

    private String sheetName;

    private int sheetIndex;

    /** Which row the column names were read from, zero-based within the sheet's used range. */
    private int headerRow;

    private List<String> columns;

    /** Exact, not an estimate — the file was parsed to find it. */
    private long rowCount;

    /**
     * True when the chosen header row produced no usable column names.
     *
     * <p>Its own flag rather than left for the caller to infer from an empty list, because the fix
     * is specific and worth prompting: the header is almost always a row or two further down.</p>
     */
    private boolean headerMissing;
}
