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

/**
 * What this system is called and how it presents itself.
 *
 * <p>Not a "company profile". This is the platform's own identity - the name in the sidebar, the
 * logo at the top of it, the address on an exported report - and the distinction matters because it
 * decides what belongs here. Anything that describes <em>this installation</em> belongs; anything
 * that describes a legal entity does not. So there is no registration number and no tax id: those
 * are facts about a company on an invoice, and nothing here is an invoice.</p>
 *
 * <p><b>Everything the application shows about itself reads from this row.</b> The name is
 * {@code Migrator} because that is what it was seeded as, not because it is hardcoded anywhere -
 * an installation that renames itself gets the new name in the sidebar, the browser tab and on
 * every report, without a rebuild.</p>
 *
 * <p>One row, created on first save. The singleton is enforced in the service rather than by the
 * schema: "exactly one" is awkward to state in DDL and is two lines of code.</p>
 *
 * <p>The logo lives in MinIO, not in a column. It is a binary blob nothing queries, and this row is
 * read on every page load.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "system_metadata")
@AllArgsConstructor
@NoArgsConstructor
public class SystemMetadata extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "system_metadata_seq_gen", sequenceName = "system_metadata_seq",
            allocationSize = 1)
    @GeneratedValue(generator = "system_metadata_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    /** What this system is called. Shown in the sidebar, the browser tab and on every report. */
    @Column(name = "name", nullable = false, length = 150)
    private String name;

    /**
     * One free-text address, not a set of numbered lines.
     *
     * <p>A single column on purpose. Address formats are not universal - line 1 / line 2 / city /
     * state / postcode is one country's postal form imposed on everybody else's, and it forces
     * people to split an address that was never structured that way and then rejoins it for display
     * anyway. Everything that renders this renders it whole.</p>
     */
    @Column(name = "address", length = 500)
    private String address;

    @Column(name = "email", length = 150)
    private String email;

    @Column(name = "phone", length = 50)
    private String phone;

    @Column(name = "website", length = 200)
    private String website;

    /**
     * A line printed at the foot of every report.
     *
     * <p>For the sentence organisations put there - a confidentiality notice, a classification.
     * Configurable rather than hardcoded because it is a legal decision, not a design one.</p>
     */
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
