package com.migrator.app.mapper.history;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.dto.res.history.HistoryStatsRes;
import com.migrator.app.dto.res.history.MigrationHistoryRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/**
 * Migration history across every project the caller may reach (Project_Requirement.md §17).
 *
 * <h3>The access rule, and why it is in the SQL</h3>
 * <p>A permission here is the conjunction the RBAC service already defines: the role grants
 * {@code MIGRATION_HISTORY:VIEW} app-wide, and project membership says where it applies. The
 * endpoint's {@code @RequiresPermission} settles the first half. The second half cannot be an
 * annotation, because this list spans projects and there is no single {@code projectId} to check -
 * so it is a predicate on every query below, exactly as {@code ProjectMapper.pickProjects} does it.
 * {@code isAdmin} is the administrator bypass, resolved by {@code PermissionService} rather
 * than guessed at here.</p>
 *
 * <p>Getting this wrong in the other direction is the real risk: a history list that leaked rows
 * would disclose which databases exist, when they were written to, and by whom. Every query in this
 * file carries the predicate, and the statistics carry it too - a total computed over runs the
 * caller cannot see would leak the same facts in aggregate.</p>
 */
@Mapper
public interface MigrationHistoryMapper {

    /**
     * The filtered history, newest first.
     *
     * <p>Every value comes off {@code migration_runs} itself, apart from the project name and the
     * two user names. The source and destination in particular are the run's own snapshot of them,
     * not a join to the live connection: a profile can be repointed and a connection deleted, after
     * which a join would describe somewhere the data never went.</p>
     *
     * <p>The two user joins are deliberately not filtered on {@code is_active}. History says who ran
     * a migration, and that fact does not expire when the account is deactivated.</p>
     *
     * <p>{@code mapping_snapshot} is not selected. It is the largest column in the table by a wide
     * margin and nothing in a list renders it; fetching it per row would make paging through history
     * cost the size of the profiles rather than the number of runs shown.</p>
     */
    @Select("""
            select r.id                          as id,
                   r.project_id                  as projectId,
                   p.name                        as projectName,
                   r.profile_id                  as profileId,
                   r.profile_name                as profileName,
                   r.profile_version             as profileVersion,
                   r.source_connection_id        as sourceConnectionId,
                   r.source_connection_name      as sourceConnectionName,
                   r.source_environment_name     as sourceEnvironmentName,
                   r.destination_connection_id   as destinationConnectionId,
                   r.destination_connection_name as destinationConnectionName,
                   r.destination_environment_name as destinationEnvironmentName,
                   r.destination_production      as destinationProduction,
                   r.started_at                  as startedAt,
                   r.finished_at                 as finishedAt,
                   case when r.started_at is null or r.finished_at is null then null
                        else cast(extract(epoch from (r.finished_at - r.started_at)) * 1000 as bigint)
                   end                           as durationMs,
                   r.status                      as status,
                   r.trigger_kind                as triggerKind,
                   r.resumed_from_run_id         as resumedFromRunId,
                   r.total_rows                  as totalRows,
                   r.processed_rows              as processedRows,
                   r.success_rows                as successRows,
                   r.failed_rows                 as failedRows,
                   r.skipped_rows                as skippedRows,
                   (select count(*) from migration_failed_records f
                     where f.run_id = r.id and f.is_active = true and f.status = 'OPEN')
                                                 as openFailures,
                   r.error_message               as errorMessage,
                   r.created_by                  as startedById,
                   u.username                    as startedByName,
                   a.username                    as approvedByName,
                   r.approved_at                 as approvedAt
            from migration_runs r
            join projects p on p.id = r.project_id
            left join users u on u.id = r.created_by
            left join users a on a.id = r.approved_by
            where r.is_active = true
              and p.is_active = true
              -- The system administrator sees every project's runs; anybody else sees the runs of
              -- projects they created or were assigned to. Same rule as the project list, because
              -- it is the same question about the same projects.
              and (#{isAdmin} = true
                   or exists (select 1 from projects owned
                               where owned.id = r.project_id and owned.created_by = #{userId})
                   or exists (select 1 from project_members pm
                               where pm.user_id = #{userId} and pm.project_id = r.project_id
                                 and pm.is_active = true))
              and (cast(#{projectId, jdbcType=BIGINT} as bigint) is null
                   or r.project_id = #{projectId, jdbcType=BIGINT})
              and (cast(#{profileId, jdbcType=BIGINT} as bigint) is null
                   or r.profile_id = #{profileId, jdbcType=BIGINT})
              and (#{status} = '' or r.status = #{status})
              and (#{triggerKind} = '' or r.trigger_kind = #{triggerKind})
              and (cast(#{startedBy, jdbcType=BIGINT} as bigint) is null
                   or r.created_by = #{startedBy, jdbcType=BIGINT})
              and (#{productionOnly} = false or r.destination_production = true)
              and (cast(#{fromDate} as date) is null or r.started_at >= #{fromDate})
              and (cast(#{toDate} as date) is null or r.started_at < #{toDate})
              and (#{searchValue} = ''
                   or r.profile_name ilike '%' || #{searchValue} || '%'
                   or r.source_connection_name ilike '%' || #{searchValue} || '%'
                   or r.destination_connection_name ilike '%' || #{searchValue} || '%')
            order by r.id desc
            """)
    Page<MigrationHistoryRes> getHistory(@Param("userId") Long userId,
                                         @Param("isAdmin") boolean isAdmin,
                                         @Param("projectId") Long projectId,
                                         @Param("profileId") Long profileId,
                                         @Param("status") String status,
                                         @Param("triggerKind") String triggerKind,
                                         @Param("startedBy") Long startedBy,
                                         @Param("productionOnly") boolean productionOnly,
                                         @Param("fromDate") LocalDate fromDate,
                                         @Param("toDate") LocalDate toDate,
                                         @Param("searchValue") String searchValue,
                                         Page<MigrationHistoryRes> page);

    /**
     * The same set of runs, as one row of totals.
     *
     * <p>The filter clauses are repeated verbatim from the query above, and that repetition is
     * deliberate rather than something to factor out. The alternative - a shared fragment through
     * a {@code <sql>} include - would mean neither statement can be read on its own, and the
     * repository conventions here keep every filter visible inside the SQL that uses it. What
     * matters is that they stay identical, which is why they are written in the same order.</p>
     *
     * <p>The averages cover finished runs only. An unfinished run has an elapsed time and not a
     * duration, and folding one in would drag the mean downward the longer a migration ran.</p>
     */
    @Select("""
            select count(*)                                                  as runs,
                   count(*) filter (where r.status = 'COMPLETED')             as completed,
                   count(*) filter (where r.status = 'FAILED')                as failed,
                   count(*) filter (where r.status = 'CANCELLED')             as cancelled,
                   count(*) filter (where r.status in ('PENDING', 'RUNNING', 'PAUSING',
                                                       'PAUSED', 'CANCELLING')) as active,
                   coalesce(sum(rt.total), 0)                                 as tables,
                   coalesce(sum(rt.completed), 0)                             as tablesCompleted,
                   coalesce(sum(rt.failed), 0)                                as tablesFailed,
                   coalesce(sum(rt.skipped), 0)                               as tablesSkipped,
                   coalesce(sum(r.success_rows), 0)                           as successRows,
                   coalesce(sum(r.failed_rows), 0)                            as failedRows,
                   coalesce(sum(r.skipped_rows), 0)                           as skippedRows,
                   cast(avg(extract(epoch from (r.finished_at - r.started_at)) * 1000)
                        filter (where r.finished_at is not null and r.started_at is not null)
                        as bigint)                                            as averageDurationMs,
                   cast(max(extract(epoch from (r.finished_at - r.started_at)) * 1000)
                        filter (where r.finished_at is not null and r.started_at is not null)
                        as bigint)                                            as longestDurationMs,
                   case when coalesce(sum(extract(epoch from (r.finished_at - r.started_at)))
                                      filter (where r.finished_at is not null
                                                and r.started_at is not null), 0) > 0
                        then sum(r.success_rows) filter (where r.finished_at is not null)
                             / sum(extract(epoch from (r.finished_at - r.started_at)))
                               filter (where r.finished_at is not null and r.started_at is not null)
                        else null
                   end                                                        as rowsPerSecond
            from migration_runs r
            join projects p on p.id = r.project_id
            -- One pass over each run's tables rather than four correlated counts in the select
            -- list. Same answer; a quarter of the index lookups, and it reads as the one question
            -- it actually is.
            left join lateral (
                select count(*)                                          as total,
                       count(*) filter (where t.status = 'COMPLETED')    as completed,
                       count(*) filter (where t.status = 'FAILED')       as failed,
                       count(*) filter (where t.status = 'SKIPPED')      as skipped
                from migration_run_tables t
                where t.run_id = r.id and t.is_active = true
            ) rt on true
            where r.is_active = true
              and p.is_active = true
              -- The system administrator sees every project's runs; anybody else sees the runs of
              -- projects they created or were assigned to. Same rule as the project list, because
              -- it is the same question about the same projects.
              and (#{isAdmin} = true
                   or exists (select 1 from projects owned
                               where owned.id = r.project_id and owned.created_by = #{userId})
                   or exists (select 1 from project_members pm
                               where pm.user_id = #{userId} and pm.project_id = r.project_id
                                 and pm.is_active = true))
              and (cast(#{projectId, jdbcType=BIGINT} as bigint) is null
                   or r.project_id = #{projectId, jdbcType=BIGINT})
              and (cast(#{profileId, jdbcType=BIGINT} as bigint) is null
                   or r.profile_id = #{profileId, jdbcType=BIGINT})
              and (#{status} = '' or r.status = #{status})
              and (#{triggerKind} = '' or r.trigger_kind = #{triggerKind})
              and (cast(#{startedBy, jdbcType=BIGINT} as bigint) is null
                   or r.created_by = #{startedBy, jdbcType=BIGINT})
              and (#{productionOnly} = false or r.destination_production = true)
              and (cast(#{fromDate} as date) is null or r.started_at >= #{fromDate})
              and (cast(#{toDate} as date) is null or r.started_at < #{toDate})
              and (#{searchValue} = ''
                   or r.profile_name ilike '%' || #{searchValue} || '%'
                   or r.source_connection_name ilike '%' || #{searchValue} || '%'
                   or r.destination_connection_name ilike '%' || #{searchValue} || '%')
            """)
    HistoryStatsRes getStats(@Param("userId") Long userId,
                             @Param("isAdmin") boolean isAdmin,
                             @Param("projectId") Long projectId,
                             @Param("profileId") Long profileId,
                             @Param("status") String status,
                             @Param("triggerKind") String triggerKind,
                             @Param("startedBy") Long startedBy,
                             @Param("productionOnly") boolean productionOnly,
                             @Param("fromDate") LocalDate fromDate,
                             @Param("toDate") LocalDate toDate,
                             @Param("searchValue") String searchValue);

    /**
     * The projects that actually appear in the caller's history, for the screen's project filter.
     *
     * <p>Not "every project they can reach". A filter listing forty projects of which three have
     * ever run a migration is a filter that mostly returns nothing, and the empty results look like
     * a fault rather than an answer.</p>
     */
    @Select("""
            select distinct p.id as id, p.name as name
            from migration_runs r
            join projects p on p.id = r.project_id
            where r.is_active = true
              and p.is_active = true
              -- The system administrator sees every project's runs; anybody else sees the runs of
              -- projects they created or were assigned to. Same rule as the project list, because
              -- it is the same question about the same projects.
              and (#{isAdmin} = true
                   or exists (select 1 from projects owned
                               where owned.id = r.project_id and owned.created_by = #{userId})
                   or exists (select 1 from project_members pm
                               where pm.user_id = #{userId} and pm.project_id = r.project_id
                                 and pm.is_active = true))
            order by p.name
            """)
    List<com.migrator.app.core.dto.res.DropdownRes> getProjectsWithHistory(
            @Param("userId") Long userId,
            @Param("isAdmin") boolean isAdmin);

    /**
     * The profiles that actually appear in the caller's history, for the screen's profile filter.
     *
     * <p>Narrowed by the chosen project when there is one, so picking a project shortens the profile
     * list rather than leaving forty entries of which three can match. Same reasoning as the project
     * filter: a filter that mostly returns nothing reads as a fault rather than as an answer.</p>
     *
     * <p>The name comes from the <b>run</b>, not from the profile table, and the most recent run
     * wins - {@code distinct on} with {@code order by r.id desc} inside the subquery. A profile that
     * has been renamed should appear under the name it has now, while the runs underneath it keep
     * saying what they were called at the time. Joining the live profile would also drop any profile
     * that has since been deleted, and its history is exactly what somebody comes here looking
     * for.</p>
     */
    @Select("""
            select * from (
                select distinct on (r.profile_id)
                       r.profile_id   as id,
                       r.profile_name as name
                from migration_runs r
                join projects p on p.id = r.project_id
                where r.is_active = true
                  and p.is_active = true
                  and (#{isAdmin} = true
                       or exists (select 1 from project_members pm
                                   where pm.user_id = #{userId} and pm.project_id = r.project_id
                                     and pm.is_active = true))
                  and (cast(#{projectId, jdbcType=BIGINT} as bigint) is null
                       or r.project_id = #{projectId, jdbcType=BIGINT})
                order by r.profile_id, r.id desc
            ) latest
            order by latest.name
            """)
    List<com.migrator.app.core.dto.res.DropdownRes> getProfilesWithHistory(
            @Param("userId") Long userId,
            @Param("isAdmin") boolean isAdmin,
            @Param("projectId") Long projectId);
}
