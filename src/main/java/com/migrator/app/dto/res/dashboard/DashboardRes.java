package com.migrator.app.dto.res.dashboard;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * The whole dashboard in one response (Project_Requirement.md §19).
 *
 * <p>One endpoint rather than four, unlike the reports screen. The four parts are always rendered
 * together, none is useful alone, and they must describe the same instant - four calls would let the
 * counts settle before the trend arrived, so the totals and the chart beneath them could disagree
 * on screen for as long as the slowest one took. It is also the first screen after login, where a
 * single request is the difference between a page that appears and a page that assembles.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class DashboardRes {

    private DashboardCountsRes counts;

    /** How many days {@link #trend} and {@link #projects} cover - echoed back so the screen labels
     * the chart with the window the server actually used rather than the one it asked for. */
    private int windowDays;

    /** Oldest day first, one point per day, gaps filled with zeroes. */
    private List<DashboardTrendPointRes> trend;

    /** The busiest projects in the window, most active first. */
    private List<DashboardProjectRes> projects;

    /** Live runs first, then the most recent. */
    private List<DashboardRunRes> recentRuns;
}
