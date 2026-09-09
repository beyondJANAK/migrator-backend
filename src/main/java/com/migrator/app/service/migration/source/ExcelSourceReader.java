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

    @Override
    public List<SchemaColumnRes> describe(SourceHandle source, String dataset) {
        List<String> names = sheetRepository
                .findBySourceAndName(source.requireExcel().getId(), dataset)
                .map(ExcelSheets::columnsOf)
                .orElseGet(List::of);
        List<SchemaColumnRes> columns = new ArrayList<>();
        int ordinal = 1;
        for (String name : names) {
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

    private int parseKey(String afterKey) {
        try {
            return Math.max(0, Integer.parseInt(afterKey.strip()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
