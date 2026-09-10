package com.migrator.app.mapper.migration;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.dto.res.migration.MigrationRunRes;
import com.migrator.app.dto.res.migration.RunFailureSummaryRes;
import com.migrator.app.dto.res.migration.RunTableRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Optional;

@Mapper
public interface MigrationRunMapper {

    @Select("""
            select r.*, u.username as startedByName, a.username as approvedByName,
                   rejected.username as rejectedByName, rollback_user.username as rolledBackByName
            from migration_runs r
            left join users u on u.id = r.created_by
            left join users a on a.id = r.approved_by
            left join users rejected on rejected.id = r.rejected_by
            left join users rollback_user on rollback_user.id = r.rolled_back_by
            where r.id = #{runId} and r.project_id = #{projectId} and r.is_active = true
            """)
    Optional<MigrationRunRes> getRun(Long projectId, Long runId);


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
              and (coalesce(#{status}, '') = '' or r.status = #{status})
              and (cast(#{profileId, jdbcType=BIGINT} as bigint) is null
                   or r.profile_id = #{profileId, jdbcType=BIGINT})
              and (#{searchValue} = '' or r.profile_name ilike '%' || #{searchValue} || '%')
            order by r.id desc
            """)
    Page<MigrationRunRes> getRuns(Long projectId, String status, Long profileId, String searchValue, Page<MigrationRunRes> page);

    @Select("""
            select id, table_mapping_id, source_table, destination_table, run_order, status,
                   estimated_rows, processed_rows, success_rows, failed_rows, skipped_rows,
                   deferred_done, started_at, finished_at, error_message
            from migration_run_tables where run_id = #{runId} and is_active = true order by run_order
            """)
    List<RunTableRes> getRunTables(Long runId);

    @Select("""
            select error_category as category, error_column as columnName, error_message as message,
                   count(*) as occurrences from migration_failed_records
            where run_id = #{runId} and is_active = true
            group by error_category, error_column, error_message
            order by count(*) desc limit #{limit}
            """)
    List<RunFailureSummaryRes> getFailureSummary(Long runId, int limit);
}
