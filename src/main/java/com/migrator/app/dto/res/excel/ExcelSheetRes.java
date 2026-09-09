package com.migrator.app.dto.res.excel;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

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

    private boolean headerMissing;
}
