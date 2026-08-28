package com.migrator.app.mapper.migration;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.dto.res.migration.MigrationRunRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface MigrationRunMapper {

    /**
     * A project's runs, newest first.
     *
     * <p>{@code startedByName} is left-joined from the user who created the row, and the join is
     * deliberately not filtered on {@code is_active}: history says who ran a migration, and that
     * fact does not expire when the account is deactivated.</p>
     *
     * <p>The mapping snapshot is deliberately <b>not</b> selected. It is the largest column in the
     * table by a wide margin and nothing in a list renders it; fetching it per row would make paging
     * through history proportional to the size of the profiles rather than the number of runs.</p>
     */
    @Select("""
            select r.id                    as id,
                   r.project_id            as projectId,
                   r.profile_id            as profileId,
                   r.profile_name          as profileName,
                   r.profile_version       as profileVersion,
                   r.status                as status,
                   r.trigger_kind          as triggerKind,
                   r.resumed_from_run_id   as resumedFromRunId,
                   r.started_at            as startedAt,
                   r.finished_at           as finishedAt,
                   r.total_rows            as totalRows,
                   r.processed_rows        as processedRows,
                   r.success_rows          as successRows,
                   r.failed_rows           as failedRows,
                   r.skipped_rows          as skippedRows,
                   r.current_table         as currentTable,
                   r.destination_production as destinationProduction,
                   r.approved_by           as approvedBy,
                   r.approved_at           as approvedAt,
                   r.error_message         as errorMessage,
                   u.username              as startedByName
            from migration_runs r
            left join users u on u.id = r.created_by
            where r.project_id = #{projectId}
              and r.is_active = true
              and (#{status} = '' or r.status = #{status})
              and (cast(#{profileId, jdbcType=BIGINT} as bigint) is null
                   or r.profile_id = #{profileId, jdbcType=BIGINT})
              and (#{searchValue} = '' or r.profile_name ilike '%' || #{searchValue} || '%')
            order by r.id desc
            """)
    Page<MigrationRunRes> getRuns(@Param("projectId") Long projectId,
                                  @Param("status") String status,
                                  @Param("profileId") Long profileId,
                                  @Param("searchValue") String searchValue,
                                  Page<MigrationRunRes> page);
}
