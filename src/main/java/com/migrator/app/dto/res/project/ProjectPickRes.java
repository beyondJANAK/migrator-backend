package com.migrator.app.dto.res.project;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One row of the project switcher.
 *
 * <p>Deliberately narrower than {@code ProjectRes}: the switcher is a picker, not the projects
 * screen, and shipping the full row - member counts, migration defaults, status - would send data
 * nobody looks at on a request that fires every time somebody types a letter.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ProjectPickRes {

    private Long id;

    private String code;

    private String name;

    private String description;

    private int environmentCount;
}
