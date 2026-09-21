package com.migrator.app.core.utils;

import com.migrator.app.core.exception.BadRequestException;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

public final class ExcelUtil {

    /** Rows held in memory before being flushed while writing. */
    private static final int WINDOW = 500;

    /** Excel's own hard limit on a sheet name, and it refuses the file rather than truncating. */
    private static final int MAX_SHEET_NAME = 31;

    private static final int MAX_UPLOAD_BYTES = 25 * 1024 * 1024;
    private static final long MAX_EXPANDED_BYTES = 32L * 1024 * 1024;
    private static final int MAX_ZIP_ENTRIES = 10_000;

    private ExcelUtil() {
    }

    public record SheetData(String name, List<String> headers, List<Map<String, Object>> rows,
                           List<String> letterhead) {

        public SheetData(String name, List<String> headers, List<Map<String, Object>> rows) {
            this(name, headers, rows, List.of());
        }
    }

    /** Writes one or more sheets to an xlsx byte array. */
    public static byte[] write(List<SheetData> sheets) {
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(WINDOW);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle headerStyle = headerStyle(workbook);
            CellStyle titleStyle = titleStyle(workbook);
            CellStyle subtitleStyle = subtitleStyle(workbook);

            for (SheetData data : sheets) {
                Sheet sheet = workbook.createSheet(safeName(data.name(), workbook));
                int cursor = 0;

                // The letterhead, text only. A spreadsheet is a working document - somebody sorts
                // it, filters it and pastes from it - so an image floating over the grid would be
                // in the way rather than useful. The organisation's details as the first few rows
                // survive all of that, and still say whose report it is when a sheet is mailed on.
                for (int index = 0; index < data.letterhead().size(); index++) {
                    Row line = sheet.createRow(cursor++);
                    Cell cell = line.createCell(0);
                    cell.setCellValue(data.letterhead().get(index));
                    cell.setCellStyle(index == 0 ? titleStyle : subtitleStyle);
                }
                if (!data.letterhead().isEmpty()) {
                    // A blank row between the letterhead and the grid, so the header row reads as a
                    // header rather than as one more line of the address.
                    cursor++;
                }

                Row header = sheet.createRow(cursor++);
                for (int column = 0; column < data.headers().size(); column++) {
                    Cell cell = header.createCell(column);
                    cell.setCellValue(data.headers().get(column));
                    cell.setCellStyle(headerStyle);
                }
                int rowIndex = cursor;
                final int headerRowIndex = cursor - 1;
                for (Map<String, Object> row : data.rows()) {
                    Row sheetRow = sheet.createRow(rowIndex++);
                    for (int column = 0; column < data.headers().size(); column++) {
                        write(sheetRow.createCell(column), row.get(data.headers().get(column)));
                    }
                }
                // Freezing below the header is not decoration on a file whose purpose is to be
                // read and edited: knowing which column you are in at row four hundred is the
                // whole point. It has to account for the letterhead above it.
                sheet.createFreezePane(0, headerRowIndex + 1);
                // Autofilter on the header only, so the letterhead is not swept into the range.
                if (!data.headers().isEmpty() && !data.rows().isEmpty()) {
                    sheet.setAutoFilter(new CellRangeAddress(
                            headerRowIndex, headerRowIndex + data.rows().size(),
                            0, data.headers().size() - 1));
                }
                for (int column = 0; column < data.headers().size(); column++) {
                    // SXSSF cannot measure rows it has already flushed, so tracking has to be
                    // asked for before writing. Widths are clamped: one long error message must
                    // not make a column wider than the screen.
                    sheet.setColumnWidth(column, Math.clamp((data.headers().get(column).length() + 6) * 256L, 12 * 256, 60 * 256));
                }
            }
            workbook.write(out);
            workbook.close();
            return out.toByteArray();
        } catch (IOException e) {
            throw new BadRequestException("The spreadsheet could not be produced: " + e.getMessage());
        }
    }

    public static List<SheetData> read(InputStream input) {
        return read(input, 0);
    }

    // A workbook is read from a file rather than a stream because ZipInputStream cannot read one:
    // xlsx entry sizes live in the central directory, and POI's own output leaves the local headers
    // zeroed, so a streaming read fails with "invalid entry size". ZipFile and WorkbookFactory
    // both reach the central directory.
    private static Path spool(InputStream input) throws IOException {
        byte[] bytes = input.readNBytes(MAX_UPLOAD_BYTES + 1);
        if (bytes.length > MAX_UPLOAD_BYTES) throw new BadRequestException("Workbook exceeds 25 MB.");
        Path spooled = Files.createTempFile("migrator-workbook-", ".tmp");
        try {
            Files.write(spooled, bytes);
            if (bytes.length >= 2 && bytes[0] == 'P' && bytes[1] == 'K') {
                assertNotAZipBomb(spooled);
            }
            return spooled;
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(spooled);
            throw e;
        }
    }

    private static void assertNotAZipBomb(Path spooled) throws IOException {
        try (ZipFile zip = new ZipFile(spooled.toFile())) {
            byte[] buffer = new byte[8192];
            long expanded = 0;
            int entries = 0;
            var remaining = zip.entries();
            while (remaining.hasMoreElements()) {
                if (++entries > MAX_ZIP_ENTRIES) throw new BadRequestException("Workbook has too many ZIP entries.");
                try (InputStream entry = zip.getInputStream(remaining.nextElement())) {
                    int read;
                    while ((read = entry.read(buffer)) != -1) {
                        expanded += read;
                        if (expanded > MAX_EXPANDED_BYTES) throw new BadRequestException("Workbook exceeds the 32 MB expanded-data limit. Split it into smaller files.");
                    }
                }
            }
        }
    }

    public static List<SheetData> read(InputStream input, int headerRow) {
        Path spooled = null;
        try {
            spooled = spool(input);
            return read(WorkbookFactory.create(spooled.toFile(), null, true), headerRow);
        } catch (IOException | RuntimeException e) {
            throw new BadRequestException("That file could not be read as a spreadsheet: "
                    + e.getMessage());
        } finally {
            deleteQuietly(spooled);
        }
    }

    private static void deleteQuietly(Path spooled) {
        if (spooled == null) return;
        try {
            Files.deleteIfExists(spooled);
        } catch (IOException ignored) {
            // A temp file left behind is the operating system's problem, not the caller's.
        }
    }

    private static List<SheetData> read(Workbook source, int headerRow) throws IOException {
        try (Workbook workbook = source) {
            List<SheetData> sheets = new ArrayList<>();
            for (int index = 0; index < workbook.getNumberOfSheets(); index++) {
                Sheet sheet = workbook.getSheetAt(index);
                Row headerRowCells = sheet.getRow(sheet.getFirstRowNum() + Math.max(0, headerRow));
                if (headerRowCells == null) {
                    // A sheet with nothing on the chosen header row still exists and still has a
                    // name; returning it empty is more useful than dropping it silently, because
                    // the picker can then say "no columns found on row N" rather than omitting it.
                    sheets.add(new SheetData(sheet.getSheetName(), List.of(), List.of()));
                    continue;
                }
                List<String> headers = new ArrayList<>();
                for (int column = 0; column < headerRowCells.getLastCellNum(); column++) {
                    String name = read(headerRowCells.getCell(column));
                    headers.add(name == null ? "" : name.strip());
                }
                List<Map<String, Object>> rows = new ArrayList<>();
                for (int r = headerRowCells.getRowNum() + 1; r <= sheet.getLastRowNum(); r++) {
                    Row row = sheet.getRow(r);
                    if (row == null) {
                        continue;
                    }
                    Map<String, Object> values = new LinkedHashMap<>();
                    boolean anything = false;
                    for (int column = 0; column < headers.size(); column++) {
                        String header = headers.get(column);
                        if (header.isEmpty()) {
                            continue;
                        }
                        String value = read(row.getCell(column));
                        values.put(header, value);
                        anything |= value != null && !value.isBlank();
                    }
                    // Blank rows are what a spreadsheet is full of below the last real one.
                    if (anything) {
                        rows.add(values);
                    }
                }
                sheets.add(new SheetData(sheet.getSheetName(), headers, rows));
            }
            return sheets;
        }
    }

    private static void write(Cell cell, Object value) {
        if (value == null) {
            cell.setBlank();
        } else if (value instanceof Number number) {
            cell.setCellValue(number.doubleValue());
        } else if (value instanceof Boolean flag) {
            cell.setCellValue(flag);
        } else {
            cell.setCellValue(String.valueOf(value));
        }
    }

    private static String read(Cell cell) {
        if (cell == null) {
            return null;
        }
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue();
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case NUMERIC -> numeric(cell);
            case FORMULA -> formula(cell);
            default -> null;
        };
    }

    private static String numeric(Cell cell) {
        if (DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue().toString();
        }
        return BigDecimal.valueOf(cell.getNumericCellValue())
                .stripTrailingZeros()
                .toPlainString();
    }

    private static String formula(Cell cell) {
        // The cached result, not the formula. Evaluating it would need the workbook's whole
        // dependency graph, and what the file shows is what the person meant.
        try {
            return cell.getCachedFormulaResultType() == CellType.NUMERIC
                    ? numeric(cell) : cell.getStringCellValue();
        } catch (IllegalStateException e) {
            return null;
        }
    }

    /** The company name at the top of a sheet: larger, bold, and unmistakably a heading. */
    private static CellStyle titleStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 14);
        style.setFont(font);
        return style;
    }

    /** The address and contact lines under it: quieter, so the name still leads. */
    private static CellStyle subtitleStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setFontHeightInPoints((short) 10);
        font.setColor(IndexedColors.GREY_50_PERCENT.getIndex());
        style.setFont(font);
        return style;
    }

    private static CellStyle headerStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        style.setFont(font);
        // A filled header row rather than bold text alone: on a wide sheet the eye loses the top
        // line while scrolling sideways, and a tint is what brings it back.
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setBorderBottom(BorderStyle.THIN);
        return style;
    }

    private static String safeName(String requested, Workbook workbook) {
        String base = WorkbookUtil.createSafeSheetName(
                requested == null || requested.isBlank() ? "Sheet" : requested);
        if (base.length() > MAX_SHEET_NAME) {
            base = base.substring(0, MAX_SHEET_NAME);
        }
        String name = base;
        int suffix = 2;
        while (workbook.getSheet(name) != null) {
            String tail = " (" + suffix++ + ")";
            name = base.substring(0, Math.min(base.length(), MAX_SHEET_NAME - tail.length())) + tail;
        }
        return name;
    }
}
