package com.migrator.app.service.report;

import com.migrator.app.core.utils.ExcelUtil;
import com.migrator.app.dto.res.report.FailureReportRes;
import com.migrator.app.dto.res.report.MigrationSummaryRes;
import com.migrator.app.dto.res.report.PerformanceReportRes;
import com.migrator.app.dto.res.report.ReconciliationRes;
import com.migrator.app.dto.res.report.ReportMetaRes;
import com.migrator.app.dto.res.settings.SystemBrandRes;
import com.migrator.app.dto.res.report.RetryReportRes;
import com.migrator.app.dto.res.report.SummaryTableRes;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reports as spreadsheets (Project_Requirement.md §18).
 *
 * <p>Excel is generated here and PDF is not, and the asymmetry is deliberate. A PDF is a
 * <em>rendering</em> - layout, pagination, typography - and the screen already renders this report;
 * producing a second rendering on the server means keeping two of them in step by hand, and they
 * drift the first time either is edited. The browser prints the report it is already showing, so
 * there is one layout and it is the one people have looked at.</p>
 *
 * <p>A spreadsheet is not a rendering. It is the data in a grid, and the reason to build it here is
 * that the server already has {@link ExcelUtil} - the same writer the failed-record export uses -
 * and doing it in the browser would mean adding a spreadsheet library to the bundle to produce a
 * worse version of a file this can already write.</p>
 *
 * <p>Every report gets a "Report" sheet carrying its provenance. A spreadsheet leaves this system
 * and gets mailed around; one that cannot say which run it describes is worth nothing three months
 * later.</p>
 */
@Component
public class ReportExcelExporter {

    public byte[] migrationSummary(MigrationSummaryRes report) {
        List<String> head = letterhead(report.getMeta());
        List<ExcelUtil.SheetData> sheets = new ArrayList<>();
        sheets.add(metaSheet(report.getMeta()));

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("Total rows", report.getTotalRows());
        totals.put("Processed", report.getProcessedRows());
        totals.put("Migrated", report.getSuccessRows());
        totals.put("Failed", report.getFailedRows());
        totals.put("Skipped", report.getSkippedRows());
        totals.put("Still open", report.getOpenFailures());
        totals.put("Duration (ms)", report.getDurationMs());
        totals.put("Rows/second", report.getRowsPerSecond());
        sheets.add(pairs("Totals", totals, head));
        sheets.add(tableSheet("By table", report.getTables(), head));
        return ExcelUtil.write(sheets);
    }

    public byte[] failureReport(FailureReportRes report) {
        List<String> head = letterhead(report.getMeta());
        List<ExcelUtil.SheetData> sheets = new ArrayList<>();
        sheets.add(metaSheet(report.getMeta()));

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("Total failures", report.getTotalFailures());
        totals.put("Blocked by another record", report.getDependencyFailures());
        totals.put("Still open", report.getOpenFailures());
        totals.put("Resolved", report.getResolvedFailures());
        totals.put("Discarded", report.getDiscardedFailures());
        sheets.add(pairs("Totals", totals, head));

        List<String> categoryHeaders = List.of("Category", "Occurrences", "% of failures");
        List<Map<String, Object>> categoryRows = new ArrayList<>();
        report.getByCategory().forEach(row -> {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("Category", row.getCategory() == null ? null : row.getCategory().getLabel());
            line.put("Occurrences", row.getOccurrences());
            line.put("% of failures", row.getPercentage());
            categoryRows.add(line);
        });
        sheets.add(new ExcelUtil.SheetData("By category", categoryHeaders, categoryRows, head));

        List<String> tableHeaders = List.of("Destination table", "Occurrences", "Still open");
        List<Map<String, Object>> tableRows = new ArrayList<>();
        report.getByTable().forEach(row -> {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("Destination table", row.getDestinationTable());
            line.put("Occurrences", row.getOccurrences());
            line.put("Still open", row.getOpenOccurrences());
            tableRows.add(line);
        });
        sheets.add(new ExcelUtil.SheetData("By table", tableHeaders, tableRows, head));

        List<String> detailHeaders = List.of("Occurrences", "Category", "Table", "Column",
                "Message", "Example record", "Example key");
        List<Map<String, Object>> detailRows = new ArrayList<>();
        report.getDetails().forEach(detail -> {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("Occurrences", detail.getOccurrences());
            line.put("Category", detail.getCategory() == null ? null : detail.getCategory().getLabel());
            line.put("Table", detail.getDestinationTable());
            line.put("Column", detail.getColumnName());
            line.put("Message", detail.getMessage());
            line.put("Example record", detail.getExampleRecordId());
            line.put("Example key", detail.getExampleReference());
            detailRows.add(line);
        });
        sheets.add(new ExcelUtil.SheetData("Failures", detailHeaders, detailRows, head));
        return ExcelUtil.write(sheets);
    }

    public byte[] performanceReport(PerformanceReportRes report) {
        List<String> head = letterhead(report.getMeta());
        List<ExcelUtil.SheetData> sheets = new ArrayList<>();
        sheets.add(metaSheet(report.getMeta()));

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("Total duration (ms)", report.getTotalDurationMs());
        totals.put("Time inside tables (ms)", report.getTableTimeMs());
        totals.put("Rows migrated", report.getSuccessRows());
        totals.put("Rows/second", report.getRowsPerSecond());
        totals.put("Batch size", report.getBatchSize());
        totals.put("Slowest table", report.getSlowestTable());
        totals.put("Slowest table share (%)", report.getSlowestTableSharePercent());
        sheets.add(pairs("Totals", totals, head));
        sheets.add(tableSheet("By table", report.getTables(), head));
        return ExcelUtil.write(sheets);
    }

    public byte[] retryReport(RetryReportRes report) {
        List<String> head = letterhead(report.getMeta());
        List<ExcelUtil.SheetData> sheets = new ArrayList<>();
        sheets.add(metaSheet(report.getMeta()));

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("Failures recorded", report.getTotalFailures());
        totals.put("Corrected", report.getCorrected());
        totals.put("Retry attempts", report.getRetryAttempts());
        totals.put("Resolved", report.getResolved());
        totals.put("Still open", report.getStillOpen());
        totals.put("Discarded", report.getDiscarded());
        totals.put("Needed more than one attempt", report.getNeededMultipleAttempts());
        sheets.add(pairs("Totals", totals, head));

        List<String> actorHeaders = List.of("Who", "Corrections", "Retries", "Resolved",
                "Discarded", "Last action");
        List<Map<String, Object>> actorRows = new ArrayList<>();
        report.getByActor().forEach(actor -> {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("Who", actor.getActorName());
            line.put("Corrections", actor.getCorrections());
            line.put("Retries", actor.getRetries());
            line.put("Resolved", actor.getResolutions());
            line.put("Discarded", actor.getDiscards());
            line.put("Last action", text(actor.getLastActionAt()));
            actorRows.add(line);
        });
        sheets.add(new ExcelUtil.SheetData("Who did what", actorHeaders, actorRows, head));

        List<String> discardHeaders = List.of("Reason", "Table", "Records");
        List<Map<String, Object>> discardRows = new ArrayList<>();
        report.getDiscards().forEach(discard -> {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("Reason", discard.getReason());
            line.put("Table", discard.getDestinationTable());
            line.put("Records", discard.getRecords());
            discardRows.add(line);
        });
        sheets.add(new ExcelUtil.SheetData("Discarded", discardHeaders, discardRows, head));
        return ExcelUtil.write(sheets);
    }

    public byte[] reconciliation(ReconciliationRes report) {
        List<String> head = letterhead(report.getMeta());
        List<ExcelUtil.SheetData> sheets = new ArrayList<>();
        sheets.add(metaSheet(report.getMeta()));

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("Reconciled", report.isReconciled() ? "Yes" : "No");
        totals.put("Tables checked", report.getTablesChecked());
        totals.put("Matched", report.getTablesMatched());
        totals.put("Mismatched", report.getTablesMismatched());
        totals.put("Not verified", report.getTablesNotVerified());
        sheets.add(pairs("Verdict", totals, head));

        List<String> headers = List.of("Source", "Destination", "Entity", "Verdict",
                "Source rows", "Written by run", "Expected", "Delta", "Destination rows",
                "Failed", "Skipped", "Checksum column", "Source checksum", "Destination checksum",
                "Detail");
        List<Map<String, Object>> rows = new ArrayList<>();
        report.getTables().forEach(table -> {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("Source", table.getSourceTable());
            line.put("Destination", table.getDestinationTable());
            line.put("Entity", table.getLogicalEntity());
            line.put("Verdict", table.getVerdict() == null ? null : table.getVerdict().getLabel());
            line.put("Source rows", table.getSourceRows());
            line.put("Written by run", table.getWrittenByRun());
            line.put("Expected", table.getExpectedRows());
            line.put("Delta", table.getRowDelta());
            line.put("Destination rows", table.getDestinationRows());
            line.put("Failed", table.getFailedRows());
            line.put("Skipped", table.getSkippedRows());
            line.put("Checksum column", table.getChecksumColumn());
            line.put("Source checksum", table.getSourceChecksum());
            line.put("Destination checksum", table.getDestinationChecksum());
            line.put("Detail", table.getDetail());
            rows.add(line);
        });
        sheets.add(new ExcelUtil.SheetData("Reconciliation", headers, rows, head));
        return ExcelUtil.write(sheets);
    }

    // --- shared sheets ---------------------------------------------------------------------------

    /**
     * The company letterhead, as the lines that go above a sheet's grid.
     *
     * <p>Text only, and that is the right answer for a spreadsheet rather than a limitation. A
     * sheet is a working document — somebody sorts it, filters it, pastes from it — and an image
     * floating over the grid would be in the way through all of that. The organisation's details as
     * the first few rows survive sorting and still say whose report it is when a sheet is mailed on.
     * The PDF, which is a document rather than a workspace, gets the logo.</p>
     *
     * <p>Empty when no company profile is configured, and the sheet simply starts at its header
     * row. A report that refused to export because nobody had filled in an address would be holding
     * real work hostage to a cosmetic setting.</p>
     */
    private List<String> letterhead(ReportMetaRes meta) {
        SystemBrandRes system = meta.getSystem();
        if (system == null || !notBlank(system.getName())) {
            return List.of();
        }
        List<String> lines = new ArrayList<>();
        lines.add(system.getName());
        if (notBlank(system.getAddress())) {
            lines.add(system.getAddress());
        }

        List<String> contact = new ArrayList<>();
        if (notBlank(system.getPhone())) {
            contact.add(system.getPhone());
        }
        if (notBlank(system.getEmail())) {
            contact.add(system.getEmail());
        }
        if (notBlank(system.getWebsite())) {
            contact.add(system.getWebsite());
        }
        if (!contact.isEmpty()) {
            lines.add(String.join("  \u00b7  ", contact));
        }

        // What this document is, immediately under who produced it — so a printed sheet is
        // self-describing without anybody having to open the Report tab.
        lines.add(meta.getTitle() + "  —  run #" + meta.getRunId()
                + " \u00b7 " + nullToDash(meta.getProfileName()));
        return lines;
    }

    private boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private String nullToDash(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }


    /** Provenance. A spreadsheet gets mailed around; one that cannot say what it describes is junk. */
    private ExcelUtil.SheetData metaSheet(ReportMetaRes meta) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("Report", meta.getTitle());
        values.put("Run", meta.getRunId());
        values.put("Project", meta.getProjectName());
        values.put("Profile", meta.getProfileName() + " (v" + meta.getProfileVersion() + ")");
        values.put("Source", meta.getSourceName());
        values.put("Destination", meta.getDestinationName());
        values.put("Destination is production", meta.isDestinationProduction() ? "Yes" : "No");
        values.put("Run status", meta.getRunStatus());
        values.put("Run started", text(meta.getRunStartedAt()));
        values.put("Run finished", text(meta.getRunFinishedAt()));
        values.put("Run started by", meta.getStartedByName());
        values.put("Report generated", text(meta.getGeneratedAt()));
        values.put("Report generated by", meta.getGeneratedByName());
        return pairs("Report", values, letterhead(meta));
    }

    /** A two-column name/value sheet — the shape every "totals" block takes. */
    private ExcelUtil.SheetData pairs(String name, Map<String, Object> values,
                                      List<String> letterhead) {
        List<Map<String, Object>> rows = new ArrayList<>();
        values.forEach((key, value) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("Field", key);
            row.put("Value", value);
            rows.add(row);
        });
        return new ExcelUtil.SheetData(name, List.of("Field", "Value"), rows, letterhead);
    }

    private ExcelUtil.SheetData tableSheet(String name, List<SummaryTableRes> tables,
                                           List<String> letterhead) {
        List<String> headers = List.of("#", "Source", "Destination", "Status", "Estimated",
                "Processed", "Migrated", "Failed", "Skipped", "Duration (ms)", "Rows/second",
                "% of table time", "Error");
        List<Map<String, Object>> rows = new ArrayList<>();
        tables.forEach(table -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("#", table.getRunOrder() + 1);
            row.put("Source", table.getSourceTable());
            row.put("Destination", table.getDestinationTable());
            row.put("Status", table.getStatus());
            row.put("Estimated", table.getEstimatedRows());
            row.put("Processed", table.getProcessedRows());
            row.put("Migrated", table.getSuccessRows());
            row.put("Failed", table.getFailedRows());
            row.put("Skipped", table.getSkippedRows());
            row.put("Duration (ms)", table.getDurationMs());
            row.put("Rows/second", table.getRowsPerSecond());
            row.put("% of table time", table.getShareOfTimePercent());
            row.put("Error", table.getErrorMessage());
            rows.add(row);
        });
        return new ExcelUtil.SheetData(name, headers, rows, letterhead);
    }

    private String text(java.time.LocalDateTime value) {
        return value == null ? null : value.toString();
    }
}
