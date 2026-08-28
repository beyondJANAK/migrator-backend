package com.migrator.app.dto.res.settings;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * The system's identity as text, carried on every report.
 *
 * <p>The same fields as {@link SystemMetadataRes} minus the logo, and that omission is the whole
 * reason this type exists: a report is fetched once per tab, and embedding a base64 image in each
 * would send the logo five times to draw it once. The frontend reads the image separately, once.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class SystemBrandRes {

    private String name;

    private String address;

    private String email;

    private String phone;

    private String website;

    private String reportFooter;
}
