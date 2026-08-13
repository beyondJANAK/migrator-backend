package com.migrator.app.dto.res.project;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A project row for the list and detail screens. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ProjectRes {
    private Long id;
    private String code;
    private String name;
    private String description;

    /** {@code ACTIVE} or {@code ARCHIVED}. */
    private String status;

    private int batchSize;
    private boolean stopOnError;

    /** Serialized as "active" - Lombok's getter is isActive(), which Jackson reads as that name. */
    private boolean isActive;

    /**
     * Distinct users holding a role in this project, counted in SQL - the list screen would
     * otherwise issue an N+1 lookup per row.
     */
    private long memberCount;

    /** Environments defined in this project (Project_Requirement.md §3). */
    private long environmentCount;
}
