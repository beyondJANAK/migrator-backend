package com.migrator.app.dto.res.init;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * One screen the current user may see, with exactly the actions they hold on it. Only modules the
 * user has at least VIEW on are returned at all - the frontend renders its sidebar straight from
 * this list and its buttons from {@link #permissions}.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ModuleRes {
    private String code;
    private String name;
    private String route;
    private String icon;
    private String parentCode;

    /**
     * {@code SYSTEM} or {@code PROJECT}. The frontend needs it to know which screens are reached
     * inside a project (and therefore also need a project and environment) and which stand alone.
     */
    private String scope;
    private int displayOrder;

    /** Action names held on this module, e.g. {@code ["VIEW", "CREATE"]}. */
    private List<String> permissions;
}
