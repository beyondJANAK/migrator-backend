package com.migrator.app.service.migration.source;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.migrator.app.entity.excel.ExcelSheet;

import java.util.ArrayList;
import java.util.List;

/** Shared details of how a sheet is represented, so the reader and the import service agree. */
public final class ExcelSheets {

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
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    public static String toJson(List<String> columns) {
        try {
            return MAPPER.writeValueAsString(columns);
        } catch (JsonProcessingException e) {
            return "[]";
        }
    }
}
