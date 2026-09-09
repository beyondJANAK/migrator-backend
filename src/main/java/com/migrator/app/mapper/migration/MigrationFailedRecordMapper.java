package com.migrator.app.mapper.migration;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.dto.res.migration.FailedRecordRes;
import com.migrator.app.dto.res.migration.RecordEventRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface MigrationFailedRecordMapper {

    @Select("""
            select f.id                 as id,
                   f.run_id             as runId,
                   f.table_mapping_id   as tableMappingId,
                   f.source_table       as sourceTable,
                   f.destination_table  as destinationTable,
                   f.source_reference   as sourceReference,
                   f.error_category     as errorCategory,
                   f.error_column       as errorColumn,
                   f.error_message      as errorMessage,
                   f.error_code         as errorCode,
                   f.failure_kind       as failureKind,
                   f.status             as status,
                   f.retry_count        as retryCount,
                   f.corrected_payload is not null as corrected,
                   f.last_retry_at      as lastRetryAt,
                   f.resolved_at        as resolvedAt,
                   f.destination_key    as destinationKey,
                   f.discard_reason     as discardReason,
                   f.created_date       as failedAt
            from migration_failed_records f
            where f.run_id = #{runId}
              and f.is_active = true
              and (#{status} = '' or f.status = #{status})
              and (#{failureKind} = '' or f.failure_kind = #{failureKind})
              and (#{errorCategory} = '' or f.error_category = #{errorCategory})
              and (#{destinationTable} = '' or f.destination_table = #{destinationTable})
              and (#{searchValue} = ''
                   or f.source_reference ilike '%' || #{searchValue} || '%'
                   or f.error_message ilike '%' || #{searchValue} || '%')
            order by f.id
            """)
    Page<FailedRecordRes> getRecords(Long runId, String status, String failureKind, String errorCategory, String destinationTable, String searchValue, Page<FailedRecordRes> page);

    @Select("""
            select e.id, e.event_type, e.detail, e.payload, e.created_date as occurredAt,
                   u.username as actorName
            from migration_record_events e left join users u on u.id = e.created_by
            where e.failed_record_id = #{recordId} order by e.id
            """)
    List<RecordEventRes> getRecordEvents(Long recordId);
}
