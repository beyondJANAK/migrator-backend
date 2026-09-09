package com.migrator.app.entity.settings;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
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
@Table(name = "system_metadata")
@AllArgsConstructor
@NoArgsConstructor
public class SystemMetadata extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "system_metadata_seq_gen", sequenceName = "system_metadata_seq", allocationSize = 1)
    @GeneratedValue(generator = "system_metadata_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    /** What this system is called. Shown in the sidebar, the browser tab and on every report. */
    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "address", length = 500)
    private String address;

    @Column(name = "email", length = 150)
    private String email;

    @Column(name = "phone", length = 50)
    private String phone;

    @Column(name = "website", length = 200)
    private String website;

    @Column(name = "report_footer", length = 500)
    private String reportFooter;

    /** MinIO object key for the logo. Null until one is uploaded. */
    @Column(name = "logo_object_key", length = 255)
    private String logoObjectKey;

    @Column(name = "logo_content_type", length = 100)
    private String logoContentType;

    @Column(name = "logo_file_name", length = 255)
    private String logoFileName;
}
