package com.migrator.app.mapper.dashboard;

import com.migrator.app.dto.res.dashboard.DashboardCountsRes;
import com.migrator.app.dto.res.dashboard.DashboardFailureRes;
import com.migrator.app.dto.res.dashboard.DashboardProjectRes;
import com.migrator.app.dto.res.dashboard.DashboardRunRes;
import com.migrator.app.dto.res.dashboard.DashboardTrendPointRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface DashboardMapper {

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
    DashboardCountsRes getCounts(Long userId, boolean isAdmin, boolean includeUsers);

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
    List<DashboardTrendPointRes> getTrend(Long userId, boolean isAdmin, int days);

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
    List<DashboardProjectRes> getProjectActivity(Long userId, boolean isAdmin, int days, int limit);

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
    List<DashboardRunRes> getRecentRuns(Long userId, boolean isAdmin, int limit);

    @Select("""
            with visible_projects as (
                select p.id
                from projects p
                where p.is_active = true
                  and (#{isAdmin} = true
                       or p.created_by = #{userId}
                       or exists (select 1 from project_members pm
                                   where pm.user_id = #{userId} and pm.project_id = p.id
                                     and pm.is_active = true))
            ),
            visible_runs as (
                select r.id
                from migration_runs r
                join visible_projects vp on vp.id = r.project_id
                where r.is_active = true
                  and r.started_at >= current_date - cast(#{days} as int) + 1
            )
            select f.error_category                          as category,
                   count(*)                                  as total,
                   count(*) filter (where f.status = 'OPEN') as open
            from migration_failed_records f
            join visible_runs vr on vr.id = f.run_id
            where f.is_active = true
            group by f.error_category
            order by count(*) desc, f.error_category
            limit #{limit}
            """)
    List<DashboardFailureRes> getFailureCategories(Long userId, boolean isAdmin, int days, int limit);
}
