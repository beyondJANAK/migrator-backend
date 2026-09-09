package com.migrator.app.dto.res.excel;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;
import java.util.Map;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class SheetPreviewRes {

    private String sheetName;

    private int headerRow;

    private List<String> columns;

    /** Values keyed by column name — everything is text, because a spreadsheet has no types. */
    private List<Map<String, Object>> rows;

    private long totalRows;

    private int skippedRows;
}
