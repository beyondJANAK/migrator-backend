package com.migrator.app.dto.res.dashboard;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/**
 * One day of migration activity, for the dashboard's trend (Project_Requirement.md §19).
 *
 * <p>The counterweight to {@link DashboardCountsRes}. An all-time total says how much this platform
 * has done and nothing about whether it is doing it well <em>now</em> - a hundred failures out of
 * ten thousand runs reads as fine until you notice ninety of them were yesterday. A shape over time
 * is the only form in which that is visible.</p>
 *
 * <p>Days with no runs are included with zeroes rather than omitted. A chart drawn from only the
 * days that had activity compresses a quiet fortnight into the same width as a busy one, which
 * misrepresents exactly the thing it is drawn to show.</p>
 */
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
