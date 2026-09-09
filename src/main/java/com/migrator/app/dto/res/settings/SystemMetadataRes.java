package com.migrator.app.dto.res.settings;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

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

    private String logoDataUri;

    /** True once a name is set - which is all it takes for the identity to be worth showing. */
    private boolean configured;
}
