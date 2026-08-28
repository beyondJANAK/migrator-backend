package com.migrator.app.service.migration.source;

import com.migrator.app.core.utils.ExcelUtil;
import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.profile.TableMappingRes;
import com.migrator.app.entity.excel.ExcelSheet;
import com.migrator.app.entity.excel.ExcelSource;
import com.migrator.app.enums.profile.SourceKind;
import com.migrator.app.repo.excel.ExcelSheetRepository;
import com.migrator.app.service.excel.WorkbookReader;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A sheet of an uploaded workbook, as rows with named columns (Project_Requirement.md §7).
 *
 * <p>The second implementation of {@link SourceReader}, and the reason the interface exists. Nothing
 * downstream of it knows a spreadsheet is involved: the rows it returns go through the same
 * {@code RowComposer}, the same validation, the same lookups and the same identity map as rows read
 * out of PostgreSQL, and land in the same failed-record queue when they are rejected.</p>
 *
 * <h3>The key column is the row number</h3>
 * <p>A sheet has no primary key, so the resumable walk keys on position instead - and that is
 * <em>more</em> reliable here than a primary key is on a database, not less. A stored workbook is
 * immutable: it cannot gain rows between two batches, so row 4,102 is the same row on a resume next
 * week as it was before the pause. The keyset machinery on the database side exists precisely to
 * survive concurrent writes that a file cannot have.</p>
 *
 * <h3>What a sheet cannot do, said plainly</h3>
 * <p>There are no types, no null/not-null, no primary keys and no foreign keys in a spreadsheet.
 * {@link #describe} says so through the shape it returns rather than by inventing them: every column
 * is {@code text} and nullable. Guessing types from the first few rows is the obvious alternative
 * and it is a trap - the column that looks like an integer for four hundred rows and then holds
 * "N/A" is the one that breaks a migration at three in the morning. The destination's own types are
 * what the values are cast to, and that check is real; a guess here would only hide it.</p>
 */
@Component
@RequiredArgsConstructor
public class ExcelSourceReader implements SourceReader {

    private final WorkbookReader workbookReader;
    private final ExcelSheetRepository sheetRepository;

    /** Spreadsheets carry no types. Everything is text and the destination does the casting. */
    private static final String CELL_TYPE = "text";

    @Override
    public SourceKind kind() {
        return SourceKind.EXCEL;
    }

    @Override
    public List<String> listDatasets(SourceHandle source) {
        return sheetRepository.findBySource(source.requireExcel().getId()).stream()
                .map(ExcelSheet::getSheetName)
                .toList();
    }

    /**
     * A sheet's columns, from the header row recorded at upload.
     *
     * <p>Read from {@code excel_sheets} rather than by opening the file, so building a mapping never
     * touches object storage. The columns were extracted once, when the workbook was uploaded and
     * parsed; asking again would download megabytes to answer a question already answered.</p>
     */
    @Override
    public List<SchemaColumnRes> describe(SourceHandle source, String dataset) {
        ExcelSheet sheet = sheetRepository
                .findBySourceAndName(source.requireExcel().getId(), dataset)
                .orElse(null);
        if (sheet == null) {
            return List.of();
        }
        List<SchemaColumnRes> columns = new ArrayList<>();
        int ordinal = 1;
        for (String name : ExcelSheets.columnsOf(sheet)) {
            columns.add(SchemaColumnRes.builder()
                    .columnName(name)
                    .dataType(CELL_TYPE)
                    .nullable(true)
                    .primaryKey(false)
                    .generated(false)
                    .ordinalPosition(ordinal++)
                    .build());
        }
        return columns;
    }

    /**
     * Always {@link ExcelSheets#ROW_KEY}, the synthetic row number.
     *
     * <p>Never null, unlike the database reader's answer. Every sheet is resumable, because position
     * in an immutable file is always a valid key - there is no equivalent here of a table with no
     * single-column primary key.</p>
     */
    @Override
    public String keyColumnFor(SourceHandle source, TableMappingRes table,
                               List<SchemaColumnRes> schema) {
        return ExcelSheets.ROW_KEY;
    }

    @Override
    public Batch read(SourceHandle source, TableMappingRes table,
                      Map<String, List<SchemaColumnRes>> schemaByDataset,
                      String keyColumn, String afterKey, int batchSize) {
        ExcelSource workbook = source.requireExcel();
        ExcelSheet sheet = sheetRepository
                .findBySourceAndName(workbook.getId(), table.getSourceTable())
                .orElse(null);
        if (sheet == null) {
            return Batch.empty(afterKey);
        }

        ExcelUtil.SheetData data =
                workbookReader.sheet(workbook, sheet.getSheetName(), sheet.getHeaderRow());
        int from = afterKey == null ? 0 : parseKey(afterKey);
        if (from >= data.rows().size()) {
            return Batch.empty(afterKey);
        }
        int to = Math.min(data.rows().size(), from + Math.max(1, batchSize));

        List<Map<String, Object>> rows = new ArrayList<>(to - from);
        for (int index = from; index < to; index++) {
            // A copy, with the row number added. The cached parse is shared between every batch and
            // every concurrent run reading this workbook, so handing out its own maps would let one
            // run's transformations be visible to another's.
            Map<String, Object> row = new LinkedHashMap<>(data.rows().get(index));
            row.put(ExcelSheets.ROW_KEY, index + 1);
            rows.add(row);
        }
        return new Batch(rows, String.valueOf(to));
    }

    /** The first rows of the sheet. Order is the file's own, which is the only order it has. */
    @Override
    public List<Map<String, Object>> sample(SourceHandle source, TableMappingRes table,
                                            Map<String, List<SchemaColumnRes>> schemaByDataset,
                                            int limit) {
        return read(source, table, schemaByDataset, ExcelSheets.ROW_KEY, null, limit).rows();
    }

    /** Exact, unlike the database estimate: the file was counted when it was parsed. */
    @Override
    public long estimateRows(SourceHandle source, TableMappingRes table) {
        return sheetRepository
                .findBySourceAndName(source.requireExcel().getId(), table.getSourceTable())
                .map(ExcelSheet::getRowCount)
                .orElse(0L);
    }

    /**
     * A checkpoint back to a row index.
     *
     * <p>Tolerant of nonsense: a checkpoint written by an older version, or edited by hand, restarts
     * the sheet rather than failing the run. Re-reading rows is safe - the identity map skips
     * anything already written - while a crash here would strand a run that could have finished.</p>
     */
    private int parseKey(String afterKey) {
        try {
            return Math.max(0, Integer.parseInt(afterKey.strip()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
