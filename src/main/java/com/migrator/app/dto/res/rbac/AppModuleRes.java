package com.migrator.app.dto.res.rbac;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A module definition, used by the role-management screen to render the
 * module x action permission matrix an admin ticks boxes in.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AppModuleRes {
    private Long id;
    private String code;
    private String name;
    private String route;
    private String icon;
    private String scope;
    private String parentCode;
    private int displayOrder;
}
