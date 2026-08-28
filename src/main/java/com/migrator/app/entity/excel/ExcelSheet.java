package com.migrator.app.entity.excel;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One sheet of an uploaded workbook - a source dataset in its own right (platform review §8).
 *
 * <p>A sheet is what a table is on the database side: the thing a table mapping points at, the thing
 * a column mapping's columns come from. Modelling it as its own row rather than as a name inside the
 * workbook is what lets {@code profile_table_mappings.source_table} hold a sheet name and mean it,
 * with no second mapping table and no nullable columns for the Excel case.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "excel_sheets",
        indexes = @Index(name = "idx_excel_sheet_source", columnList = "excel_source_id"))
@AllArgsConstructor
@NoArgsConstructor
public class ExcelSheet extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "excel_sheet_seq_gen", sequenceName = "excel_sheet_seq",
            allocationSize = 1)
    @GeneratedValue(generator = "excel_sheet_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "excel_source_id", nullable = false)
    private Long excelSourceId;

    @Column(name = "sheet_name", nullable = false, length = 128)
    private String sheetName;

    /** Position in the workbook, so the picker lists them in the order the file has them. */
    @Column(name = "sheet_index", nullable = false)
    private int sheetIndex;

    /**
     * Which row holds the column names, zero-based.
     *
     * <p>Configurable rather than assumed to be the first. Real spreadsheets routinely carry a title
     * row, a blank, and then the headers - and an import that read the title as the header names
     * every column after the report it came from, which fails at mapping time with an error that
     * points nowhere near the cause.</p>
     */
    @Column(name = "header_row", nullable = false)
    @Builder.Default
    private int headerRow = 0;

    /** Column names from the header row, JSON. What {@code describe()} returns without a file read. */
    @Column(name = "columns_json", columnDefinition = "text")
    private String columnsJson;

    /** Data rows below the header. Exact, not an estimate - the file was parsed to find it. */
    @Column(name = "row_count", nullable = false)
    @Builder.Default
    private long rowCount = 0;
}
