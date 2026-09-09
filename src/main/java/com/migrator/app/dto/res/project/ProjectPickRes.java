package com.migrator.app.dto.res.project;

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
public class ProjectPickRes {

    private Long id;

    private String code;

    private String name;

    private String description;

    private int environmentCount;
}
