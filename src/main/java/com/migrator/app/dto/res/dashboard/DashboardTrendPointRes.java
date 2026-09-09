package com.migrator.app.dto.res.dashboard;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class DashboardTrendPointRes {

    /** The day, by the run's start. A run that spans midnight belongs to the day it began. */
    private LocalDate day;

    private long runs;

    private long completed;

    private long failed;

    private long successRows;

    private long failedRows;
}
