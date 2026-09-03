package com.migrator.app.mapper.dashboard;

import com.migrator.app.dto.res.dashboard.DashboardCountsRes;
import com.migrator.app.dto.res.dashboard.DashboardProjectRes;
import com.migrator.app.dto.res.dashboard.DashboardRunRes;
import com.migrator.app.dto.res.dashboard.DashboardTrendPointRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * The dashboard's four aggregates (Project_Requirement.md §19).
 *
 * <h3>The access rule, and why it is in the SQL</h3>
 * <p>Same rule as {@code MigrationHistoryMapper}, for the same reason: the dashboard spans projects,
 * so there is no single {@code projectId} for a service-level assertion to check. The endpoint's
 * {@code @RequiresPermission} settles whether the caller may see a dashboard at all; <b>which</b>
 * projects it is a dashboard of is this predicate, on every query in the file.</p>
 *
 * <p>Aggregates leak differently from lists and the difference is easy to miss. A project list that
 * omits a row discloses nothing. A total computed over rows the caller cannot see discloses that
 * they exist, roughly how many, and when they were last written to - the same facts, summed. So the
 * counts carry the predicate as strictly as the lists do, and the trend and the project table carry
 * it too.</p>
 */
@Mapper
public interface DashboardMapper {

    /**
     * The headline figures, all-time and scoped to the caller.
     *
     * <p>Two common table expressions rather than eight repetitions of the access predicate: the
     * predicate is the one thing here that must be identical everywhere, and eight copies of it is
     * eight chances for one to be edited and the others not. It also means Postgres resolves the
     * visible set once instead of once per figure.</p>
     *
     * <p>{@code includeUsers} decides whether the user count is computed at all. The number belongs
     * to the Users screen, so it follows that screen's permission - and being a {@code case} in the
     * select rather than a filter in the service means an unauthorised caller's response has the
     * field null, not zero. Zero would be a wrong answer where null is an absent one.</p>
     */
    @Select("""
            with visible_projects as (
                select p.id
                from projects p
                where p.is_active = true
                  -- The system administrator sees every project; anybody else sees the projects
                  -- they created or were assigned to. Same rule as the project list, because it is
                  -- the same question about the same projects.
                  and (#{isAdmin} = true
                       or p.created_by = #{userId}
                       or exists (select 1 from project_members pm
                                   where pm.user_id = #{userId} and pm.project_id = p.id
                                     and pm.is_active = true))
            ),
            visible_runs as (
                select r.id, r.status, r.success_rows
                from migration_runs r
                join visible_projects vp on vp.id = r.project_id
                where r.is_active = true
            )
            select (select count(*) from visible_projects)                     as projects,
                   case when #{includeUsers} = true
                        then (select count(*) from users u where u.is_active = true)
                   end                                                         as users,
                   (select count(*) from visible_runs)                         as runs,
                   (select count(*) from visible_runs
                     where status in ('PENDING', 'RUNNING', 'PAUSING', 'PAUSED', 'CANCELLING'))
                                                                               as running,
                   (select count(*) from visible_runs where status = 'FAILED') as failed,
                   (select count(*) from visible_runs where status = 'COMPLETED')
                                                                               as completed,
                   -- Over finished runs only, and null rather than a number when none have
                   -- finished: a success rate over no runs is not a figure, and inventing one makes
                   -- a fresh installation look either perfect or broken.
                   (select case when count(*) filter
                                     (where status in ('COMPLETED', 'FAILED', 'CANCELLED')) = 0
                                then null
                                else round(count(*) filter (where status = 'COMPLETED') * 100.0
                                           / count(*) filter
                                             (where status in ('COMPLETED', 'FAILED', 'CANCELLED')),
                                           1)
                           end
                      from visible_runs)                                       as successRate,
                   (select coalesce(sum(success_rows), 0) from visible_runs)    as rowsMigrated,
                   (select count(*)
                      from migration_failed_records f
                      join visible_runs vr on vr.id = f.run_id
                     where f.is_active = true and f.status = 'OPEN')            as openFailures
            """)
    DashboardCountsRes getCounts(@Param("userId") Long userId,
                                 @Param("isAdmin") boolean isAdmin,
                                 @Param("includeUsers") boolean includeUsers);

    /**
     * One row per day in the window, oldest first.
     *
     * <p>Driven by {@code generate_series} and left-joined to the runs, so a day with no activity
     * comes back as zeroes instead of not coming back. Grouping the runs alone would compress a
     * quiet fortnight to the same width as a busy one, which misrepresents the one thing a trend is
     * drawn to show.</p>
     *
     * <p>A run is counted on the day it started. A migration that runs past midnight belongs to the
     * day somebody launched it, which is the day they will look for it.</p>
     */
    @Select("""
            select cast(gs.ts as date)                                as day,
                   count(r.id)                                        as runs,
                   count(r.id) filter (where r.status = 'COMPLETED')   as completed,
                   count(r.id) filter (where r.status = 'FAILED')      as failed,
                   coalesce(sum(r.success_rows), 0)                    as successRows,
                   coalesce(sum(r.failed_rows), 0)                     as failedRows
            from generate_series(current_date - cast(#{days} as int) + 1,
                                 current_date,
                                 interval '1 day') as gs(ts)
            left join migration_runs r
                   on r.started_at >= gs.ts
                  and r.started_at < gs.ts + interval '1 day'
                  and r.is_active = true
                  and (#{isAdmin} = true
                       or exists (select 1 from projects owned
                                   where owned.id = r.project_id
                                     and owned.created_by = #{userId})
                       or exists (select 1 from project_members pm
                                   where pm.user_id = #{userId} and pm.project_id = r.project_id
                                     and pm.is_active = true))
            group by gs.ts
            order by gs.ts
            """)
    List<DashboardTrendPointRes> getTrend(@Param("userId") Long userId,
                                          @Param("isAdmin") boolean isAdmin,
                                          @Param("days") int days);

    /**
     * The busiest projects in the window, most active first.
     *
     * <p>The run counts are windowed and the last run is not. The window answers "where has the work
     * been"; the last run answers "and how did it end", which is worth knowing even when it was
     * before the window - a project whose most recent run failed six weeks ago is not a project in
     * good standing, and blanking that column would imply it was.</p>
     *
     * <p>Open failures are not windowed either, for the same reason stated the other way round: an
     * open failure from three weeks back is still open, and ageing it out of the count would report
     * it as dealt with.</p>
     */
    @Select("""
            select p.id                                              as id,
                   p.name                                            as name,
                   count(r.id)                                       as runs,
                   count(r.id) filter (where r.status = 'FAILED')     as failedRuns,
                   coalesce(sum(r.success_rows), 0)                   as rowsMigrated,
                   (select count(*)
                      from migration_failed_records f
                      join migration_runs fr on fr.id = f.run_id
                     where fr.project_id = p.id
                       and f.is_active = true and f.status = 'OPEN')  as openFailures,
                   last_run.started_at                                as lastRunAt,
                   last_run.status                                    as lastRunStatus
            from projects p
            left join migration_runs r
                   on r.project_id = p.id
                  and r.is_active = true
                  and r.started_at >= current_date - cast(#{days} as int) + 1
            left join lateral (
                select lr.started_at, lr.status
                from migration_runs lr
                where lr.project_id = p.id and lr.is_active = true
                order by lr.started_at desc nulls last, lr.id desc
                limit 1
            ) last_run on true
            where p.is_active = true
              and (#{isAdmin} = true
                   or p.created_by = #{userId}
                   or exists (select 1 from project_members pm
                               where pm.user_id = #{userId} and pm.project_id = p.id
                                 and pm.is_active = true))
            group by p.id, p.name, last_run.started_at, last_run.status
            order by count(r.id) desc, last_run.started_at desc nulls last, p.name
            limit #{limit}
            """)
    List<DashboardProjectRes> getProjectActivity(@Param("userId") Long userId,
                                                 @Param("isAdmin") boolean isAdmin,
                                                 @Param("days") int days,
                                                 @Param("limit") int limit);

    /**
     * The most recent runs, live ones first.
     *
     * <p>Live first regardless of age, because those are the only rows on this list that can still
     * be acted on - paused, resumed, cancelled. Strict recency would bury a run somebody paused this
     * morning under six that finished since, which is precisely backwards.</p>
     *
     * <p>Not windowed: an installation quiet for a month should still show its last runs rather than
     * an empty panel, which reads as a fault rather than as calm.</p>
     */
    @Select("""
            select r.id                             as id,
                   r.project_id                     as projectId,
                   p.name                           as projectName,
                   r.profile_id                     as profileId,
                   r.profile_name                   as profileName,
                   r.status                         as status,
                   r.started_at                     as startedAt,
                   r.finished_at                    as finishedAt,
                   case when r.started_at is null or r.finished_at is null then null
                        else cast(extract(epoch from (r.finished_at - r.started_at)) * 1000
                                  as bigint)
                   end                              as durationMs,
                   r.total_rows                     as totalRows,
                   r.processed_rows                 as processedRows,
                   r.success_rows                   as successRows,
                   r.failed_rows                    as failedRows,
                   r.destination_production         as destinationProduction,
                   u.username                       as startedByName
            from migration_runs r
            join projects p on p.id = r.project_id
            left join users u on u.id = r.created_by
            where r.is_active = true
              and p.is_active = true
              and (#{isAdmin} = true
                   or exists (select 1 from projects owned
                               where owned.id = r.project_id and owned.created_by = #{userId})
                   or exists (select 1 from project_members pm
                               where pm.user_id = #{userId} and pm.project_id = r.project_id
                                 and pm.is_active = true))
            order by case when r.status in ('PENDING', 'RUNNING', 'PAUSING', 'PAUSED', 'CANCELLING')
                          then 0 else 1 end,
                     r.started_at desc nulls first,
                     r.id desc
            limit #{limit}
            """)
    List<DashboardRunRes> getRecentRuns(@Param("userId") Long userId,
                                        @Param("isAdmin") boolean isAdmin,
                                        @Param("limit") int limit);
}
