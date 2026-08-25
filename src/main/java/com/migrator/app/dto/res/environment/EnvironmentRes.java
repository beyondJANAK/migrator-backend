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

    private boolean enabled;

    private long memberCount;

    private boolean production;
}
