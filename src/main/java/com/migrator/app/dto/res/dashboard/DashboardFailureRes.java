package com.migrator.app.dto.res.dashboard;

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
public class DashboardFailureRes {

    private String category;

    private long total;

    /** Still unresolved, so the bar can show how much of the category is outstanding work. */
    private long open;
}
