package com.migrator.app.dto.res.excel;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;
import java.util.Map;

/**
 * The first few rows of a sheet, as they would be read (Project_Requirement.md §7, "Preview Data").
 *
 * <p>Read through the same {@code ExcelSourceReader} a migration uses, not through a separate
 * preview path. That is the point of a preview: if it parsed the file its own way it could show
 * something the run would never produce, which is worse than showing nothing.</p>
 */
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

    /**
     * Rows above the header that were skipped to reach it.
     *
     * <p>Reported so a person choosing a header row can see what they are dropping. Silently
     * discarding the first four rows of somebody's file is not something to do without saying.</p>
     */
    private int skippedRows;
}
