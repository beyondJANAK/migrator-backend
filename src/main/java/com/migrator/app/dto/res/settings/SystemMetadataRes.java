package com.migrator.app.dto.res.settings;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * What this system is called and how it presents itself.
 *
 * <p>One type serves the settings form, the sidebar, the browser tab, the PDF the browser builds and
 * the spreadsheet the server writes. That is the point of it being one type: an identity that read
 * differently depending on where it was shown is one somebody would have to reconcile by hand.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class SystemMetadataRes {

    private Long id;

    private String name;

    /** One free-text address, rendered whole wherever it appears. */
    private String address;

    private String email;

    private String phone;

    private String website;

    private String reportFooter;

    private String logoFileName;

    /**
     * The logo inline, as a {@code data:} URI. Null when none is set.
     *
     * <p>Inline rather than a URL, and that is a deliberate trade of a few kilobytes for
     * correctness. Everything here sits behind the same authentication, and an {@code <img src>}
     * cannot send an Authorization header - so a URL would mean either making the logo public or a
     * fetch-and-blob dance in every consumer. The PDF builder needs base64 anyway.</p>
     */
    private String logoDataUri;

    /** True once a name is set - which is all it takes for the identity to be worth showing. */
    private boolean configured;
}
