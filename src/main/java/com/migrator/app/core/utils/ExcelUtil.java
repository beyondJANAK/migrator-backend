package com.migrator.app.core.utils;

import com.migrator.app.core.exception.BadRequestException;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipInputStream;

/**
 * Reading and writing spreadsheets, shared by every feature that exports or imports one.
 *
 * <p>Written for the round trip rather than for either half alone: the file this produces is the
 * file it accepts back, so an export can be edited and re-uploaded without anybody being told what
 * shape to keep. That is the whole of §16's "export failed records, correct them, import them
 * again", and it only works if one class owns both ends.</p>
 *
 * <p>Writing uses {@link SXSSFWorkbook}, which keeps a sliding window of rows in memory and flushes
 * the rest to disk. An export is bounded, but the bound is tens of thousands of rows, and the
 * in-memory workbook holds every cell as an object - which is how an export of a large failed queue
 * becomes an out-of-memory error on a server doing several other things.</p>
 */
public final class ExcelUtil {

    /** Rows held in memory before being flushed while writing. */
    private static final int WINDOW = 500;

    /** Excel's own hard limit on a sheet name, and it refuses the file rather than truncating. */
    private static final int MAX_SHEET_NAME = 31;

    private ExcelUtil() {
    }

    /**
     * One sheet's worth: its column headers and its rows, each row keyed by header.
     *
     * <p>Rows are maps rather than lists so a caller cannot silently misalign a value with the wrong
     * column by building the two in different orders - the single commonest way an export goes
     * wrong, and one that produces a plausible-looking file rather than an error.</p>
     */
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
                    sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(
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
            // SXSSF writes its overflow rows to temporary files; without this they survive the JVM.
            workbook.dispose();
            return out.toByteArray();
        } catch (IOException e) {
            throw new BadRequestException("The spreadsheet could not be produced: " + e.getMessage());
        }
    }

    /**
     * Reads every sheet back, each row keyed by the header above it.
     *
     * <p>Values come back as strings. A spreadsheet has no types worth trusting - the same column
     * arrives as a number in one row and text in the next depending on what somebody typed - and the
     * caller knows what the column means, so it converts. What this does guarantee is that a number
     * does not come back as {@code 1004.0} and a date does not come back as {@code 45821}, which is
     * what naive cell reading produces and what would quietly corrupt an imported key.</p>
     */
    public static List<SheetData> read(InputStream input) {
        return read(input, 0);
    }

    /**
     * The same, with the header on a row other than the first.
     *
     * <p>Configurable because real spreadsheets routinely carry a title row, a blank, and then the
     * headers. Assuming row zero names every column after the report the file came from, which then
     * fails at mapping time with an error pointing nowhere near the cause.</p>
     *
     * <p>{@code headerRow} is relative to the sheet's first non-empty row, not to the absolute row
     * number, so it means the same thing on a sheet that starts at row 1 and one that starts at row
     * 4 - which is what a person picking "row 3" in a preview is pointing at.</p>
     */
    private static InputStream boundedWorkbook(InputStream input) throws IOException {
        byte[] bytes = input.readNBytes(25 * 1024 * 1024 + 1);
        if (bytes.length > 25 * 1024 * 1024) throw new BadRequestException("Workbook exceeds 25 MB.");
        if (bytes.length >= 2 && bytes[0] == 'P' && bytes[1] == 'K') {
            long expanded = 0;
            try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
                byte[] buffer = new byte[8192]; int entries = 0;
                while (zip.getNextEntry() != null) {
                    if (++entries > 10_000) throw new BadRequestException("Workbook has too many ZIP entries.");
                    int read;
                    while ((read = zip.read(buffer)) != -1) {
                        expanded += read;
                        if (expanded > 32L * 1024 * 1024) throw new BadRequestException("Workbook exceeds the 32 MB expanded-data limit. Split it into smaller files.");
                    }
                }
            }
        }
        return new ByteArrayInputStream(bytes);
    }

    public static List<SheetData> read(InputStream input, int headerRow) {
        try (Workbook workbook = WorkbookFactory.create(boundedWorkbook(input))) {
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
        } catch (IOException | RuntimeException e) {
            throw new BadRequestException("That file could not be read as a spreadsheet: "
                    + e.getMessage());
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

    /**
     * A numeric cell as the text somebody actually typed.
     *
     * <p>{@link BigDecimal#stripTrailingZeros()} is doing real work here: every number in a
     * spreadsheet is a double, so an id of {@code 1004} reads back as {@code 1004.0} and no longer
     * matches the row it came from. {@code toPlainString} then keeps a long id out of scientific
     * notation, which is the same bug wearing a different hat.</p>
     */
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
        font.setColor(org.apache.poi.ss.usermodel.IndexedColors.GREY_50_PERCENT.getIndex());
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
        style.setFillForegroundColor(org.apache.poi.ss.usermodel.IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
        style.setBorderBottom(org.apache.poi.ss.usermodel.BorderStyle.THIN);
        return style;
    }

    /**
     * A sheet name Excel will accept, and one that is unique within the workbook.
     *
     * <p>Both halves matter and both come from real table names: {@code WorkbookUtil} strips the
     * characters Excel forbids, and the length trim plus the numeric suffix stop two long table
     * names colliding into one sheet - which POI reports as an exception on write rather than as
     * anything a caller could have predicted.</p>
     */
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
