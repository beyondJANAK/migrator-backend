package com.migrator.app.dto.res.environment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One environment row, as shown on a project's Environments screen. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class EnvironmentRes {

    private Long id;

    private Long projectId;

    private String code;

    private String name;

    private String description;

    private int displayOrder;

    /** Operational state (§3, "Enable / Disable"), not the soft-delete flag. */
    private boolean enabled;

    /** Users holding at least one grant confined to this environment. */
    private long memberCount;
}
