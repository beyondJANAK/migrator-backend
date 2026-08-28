package com.migrator.app.mapper.migration;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.dto.res.migration.FailedRecordRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface MigrationFailedRecordMapper {

    /**
     * One run's failed-record queue, oldest first.
     *
     * <p>Oldest first rather than newest: records fail in the order the tables were migrated, so
     * this reads parents before the children that were blocked on them - which is also the order
     * somebody should fix them in.</p>
     *
     * <p>The three payload columns are deliberately <b>not</b> selected. They are by far the largest
     * thing in the table and nothing in the list renders them; fetching them per row would make
     * paging cost the size of the rows rather than the number shown. The detail read fetches them
     * for the one record being opened.</p>
     *
     * <p>{@code corrected} is computed rather than stored, so there is one fact - is there a
     * corrected payload - and no flag beside it that can disagree with it.</p>
     */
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
    Page<FailedRecordRes> getRecords(@Param("runId") Long runId,
                                     @Param("status") String status,
                                     @Param("failureKind") String failureKind,
                                     @Param("errorCategory") String errorCategory,
                                     @Param("destinationTable") String destinationTable,
                                     @Param("searchValue") String searchValue,
                                     Page<FailedRecordRes> page);
}
