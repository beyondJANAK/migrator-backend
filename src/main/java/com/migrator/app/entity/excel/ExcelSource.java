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
 * An uploaded workbook (Project_Requirement.md §7).
 *
 * <p>The file itself lives in MinIO, not here. A workbook is megabytes of zipped XML that nothing in
 * this database ever queries, and holding it in a column would make every listing of these rows drag
 * it along. What is stored here is the handle plus the facts a mapping editor needs before anybody
 * opens the file: which sheets it has, what their columns are called, and roughly how many rows -
 * so building a mapping never touches object storage.</p>
 *
 * <p><b>The file is kept after the import.</b> A migration is usually the last thing that happens
 * before a source system is switched off, and a run whose source was a spreadsheet has to remain
 * explicable afterwards: the failed-record queue can retry from its stored payloads, but "what did
 * row 4,102 actually say" is answerable only from the workbook.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "excel_sources",
        indexes = @Index(name = "idx_excel_source_project", columnList = "project_id"))
@AllArgsConstructor
@NoArgsConstructor
public class ExcelSource extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "excel_source_seq_gen", sequenceName = "excel_source_seq",
            allocationSize = 1)
    @GeneratedValue(generator = "excel_source_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** As the user named it. Shown everywhere; never used to address the object in storage. */
    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    /**
     * The MinIO object key.
     *
     * <p>Generated, not derived from the file name. Two people uploading {@code customers.xlsx} on
     * the same day must not overwrite each other, and a name that came from a user is a name that
     * can contain a path separator.</p>
     */
    @Column(name = "object_key", nullable = false, length = 255)
    private String objectKey;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    /** {@code xlsx} or {@code xls} - §7 supports both, and they are different POI formats. */
    @Column(name = "extension", nullable = false, length = 10)
    private String extension;

    @Column(name = "sheet_count", nullable = false)
    @Builder.Default
    private int sheetCount = 0;

    /**
     * Why the workbook could not be read, when it could not be.
     *
     * <p>Kept on the row rather than thrown away with the request, because the upload succeeds and
     * the parse is what fails - and a file sitting in the list with no sheets and no explanation is
     * the most confusing possible outcome.</p>
     */
    @Column(name = "parse_error", columnDefinition = "text")
    private String parseError;
}
