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
    @SequenceGenerator(name = "excel_source_seq_gen", sequenceName = "excel_source_seq", allocationSize = 1)
    @GeneratedValue(generator = "excel_source_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** As the user named it. Shown everywhere; never used to address the object in storage. */
    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "object_key", nullable = false, length = 255)
    private String objectKey;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "extension", nullable = false, length = 10)
    private String extension;

    @Column(name = "sheet_count", nullable = false)
    @Builder.Default
    private int sheetCount = 0;

    @Column(name = "parse_error", columnDefinition = "text")
    private String parseError;
}
