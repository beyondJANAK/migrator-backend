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
public class SystemBrandRes {

    private String name;

    private String address;

    private String email;

    private String phone;

    private String website;

    private String reportFooter;
}
