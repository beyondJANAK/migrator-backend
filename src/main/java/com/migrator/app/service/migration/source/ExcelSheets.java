package com.migrator.app.service.migration.source;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.migrator.app.entity.excel.ExcelSheet;

import java.util.ArrayList;
import java.util.List;

/** Shared details of how a sheet is represented, so the reader and the import service agree. */
public final class ExcelSheets {

    /**
     * The synthetic column carrying a row's position in the sheet, 1-based.
     *
     * <p>Prefixed and spelled unusually on purpose: it is added to every row the reader returns, and
     * it must not collide with a real column somebody has in their spreadsheet. A header called
     * "row" is entirely plausible; one called {@code __excel_row__} is not.</p>
     *
     * <p>It is also usable as a business key, which is the point of exposing it rather than hiding
     * it: a sheet with no natural key can still be migrated idempotently, keyed on its row number.</p>
     */
    public static final String ROW_KEY = "__excel_row__";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ExcelSheets() {
    }

    /** A sheet's stored column names. Never null - an unreadable sheet has no columns, not an error. */
    public static List<String> columnsOf(ExcelSheet sheet) {
        if (sheet.getColumnsJson() == null || sheet.getColumnsJson().isBlank()) {
            return List.of();
        }
        try {
            return MAPPER.readValue(sheet.getColumnsJson(), new TypeReference<ArrayList<String>>() {
            });
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            return List.of();
        }
    }

    public static String toJson(List<String> columns) {
        try {
            return MAPPER.writeValueAsString(columns);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            return "[]";
        }
    }
}
