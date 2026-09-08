package com.migrator.app.service.excel;

import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.storage.MinioService;
import com.migrator.app.core.storage.StorageBuckets;
import com.migrator.app.core.utils.ExcelUtil;
import com.migrator.app.entity.excel.ExcelSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads a stored workbook, and remembers the last few it read.
 *
 * <p>The cache is what makes an Excel migration viable rather than quadratic. A workbook lives in
 * object storage and is only meaningful once parsed whole; without a cache, every batch of a
 * thousand rows would download and re-parse the entire file, so a fifty-thousand-row sheet would
 * parse itself fifty times over the course of one run. With it, the first batch pays for the parse
 * and the rest are list slices.</p>
 *
 * <p>Bounded to {@value #MAX_CACHED} workbooks, evicted oldest-first. That is a real limit rather
 * than a hopeful one: parsed rows are objects on the heap, uploads are capped at
 * {@value #MAX_UPLOAD_BYTES} bytes, and a handful of concurrent migrations must not be able to add
 * up to an out-of-memory error on a server that is also serving requests.</p>
 *
 * <p><b>A stored workbook never changes</b>, which is worth stating because it is what makes the
 * caching safe and the paging resumable. A database table can gain rows between two batches and the
 * keyset walk exists to cope with that; a file in object storage is immutable, so a row number is a
 * stable key and a cached parse can never go stale.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorkbookReader {

    /** Workbooks held parsed at once. Small: each one is its whole content on the heap. */
    private static final int MAX_CACHED = 4;

    /** The largest upload accepted, so the bound above bounds something knowable. */
    public static final long MAX_UPLOAD_BYTES = 25L * 1024 * 1024;

    private final MinioService minioService;

    /**
     * Insertion-ordered and access-reordered, with eviction on put - a plain LRU. Synchronised
     * because a migration thread and a request thread can both be parsing at once.
     */
    private final Map<String, List<ExcelUtil.SheetData>> cache =
            java.util.Collections.synchronizedMap(
                    new LinkedHashMap<>(MAX_CACHED + 1, 0.75f, true) {
                        @Override
                        protected boolean removeEldestEntry(
                                Map.Entry<String, List<ExcelUtil.SheetData>> eldest) {
                            return size() > MAX_CACHED;
                        }
                    });

    /**
     * Every sheet of a workbook, parsed.
     *
     * <p>Keyed on the object key <em>and</em> the header row, because the same file read with the
     * header on row 0 and on row 2 is two different datasets with different column names - and
     * serving one from the other's cache entry would produce a mapping against columns that do not
     * exist.</p>
     */
    public synchronized List<ExcelUtil.SheetData> sheets(ExcelSource source, int headerRow) {
        String key = source.getObjectKey() + "#" + headerRow;
        List<ExcelUtil.SheetData> cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        List<ExcelUtil.SheetData> parsed = parse(source, headerRow);
        long bytes = weight(parsed);
        synchronized (cache) {
            if (bytes <= 16L * 1024 * 1024) {
                while (!cache.isEmpty() && cache.values().stream().mapToLong(WorkbookReader::weight).sum() + bytes > 32L * 1024 * 1024)
                    cache.remove(cache.keySet().iterator().next());
                cache.put(key, parsed);
            }
        }
        return parsed;
    }

    /** One sheet by name, or a clear refusal naming what the workbook actually has. */
    public ExcelUtil.SheetData sheet(ExcelSource source, String sheetName, int headerRow) {
        List<ExcelUtil.SheetData> sheets = sheets(source, headerRow);
        return sheets.stream()
                .filter(candidate -> candidate.name().equalsIgnoreCase(sheetName))
                .findFirst()
                .orElseThrow(() -> new BadRequestException(
                        "\"" + sheetName + "\" is not a sheet in " + source.getFileName()
                                + ". It has: "
                                + String.join(", ", sheets.stream().map(ExcelUtil.SheetData::name)
                                .toList()) + "."));
    }

    /** Drops a workbook from the cache - after it is deleted, or its header row is changed. */
    public void forget(ExcelSource source) {
        synchronized (cache) {
            cache.keySet().removeIf(key -> key.startsWith(source.getObjectKey() + "#"));
        }
    }

    private static long weight(List<ExcelUtil.SheetData> sheets) {
        long bytes = 0;
        for (var sheet : sheets) for (var row : sheet.rows()) {
            bytes += 64;
            for (var value : row.values()) bytes += 80L + (value instanceof String text ? 2L * text.length() : 32L);
        }
        return bytes;
    }

    private List<ExcelUtil.SheetData> parse(ExcelSource source, int headerRow) {
        try (InputStream stream = minioService.download(StorageBuckets.EXCEL_IMPORTS,
                source.getObjectKey())) {
            return ExcelUtil.read(stream, headerRow);
        } catch (IOException e) {
            throw new BadRequestException(source.getFileName()
                    + " could not be read from storage: " + e.getMessage());
        }
    }
}
