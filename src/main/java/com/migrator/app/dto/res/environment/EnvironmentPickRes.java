package com.migrator.app.dto.res.environment;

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
public class EnvironmentPickRes {

    private Long id;

    private String code;

    private String name;

    /** Drives the badge in the picker — knowing before you switch matters more than after. */
    private boolean production;

    private int connectionCount;
}
