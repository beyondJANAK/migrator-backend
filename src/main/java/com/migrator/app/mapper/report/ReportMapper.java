package com.migrator.app.mapper.report;

import com.migrator.app.dto.res.report.FailureReportRes;
import com.migrator.app.dto.res.report.RetryReportRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ReportMapper {

    @Select("""
            select f.error_category as category,
                   count(*)         as occurrences,
                   round(count(*) * 100.0 / sum(count(*)) over (), 2) as percentage
            from migration_failed_records f
            where f.run_id = #{runId} and f.is_active = true
            group by f.error_category
            order by count(*) desc
            """)
    List<FailureReportRes.CategoryCountRes> failuresByCategory(Long runId);

    @Select("""
            select f.destination_table as destinationTable,
                   count(*)            as occurrences,
                   count(*) filter (where f.status = 'OPEN') as openOccurrences
            from migration_failed_records f
            where f.run_id = #{runId} and f.is_active = true
            group by f.destination_table
            order by count(*) desc
            """)
    List<FailureReportRes.TableCountRes> failuresByTable(Long runId);

    @Select("""
            select f.error_category    as category,
                   f.error_column      as columnName,
                   f.error_message     as message,
                   count(*)            as occurrences,
                   f.destination_table as destinationTable,
                   min(f.source_reference) as exampleReference,
                   min(f.id)           as exampleRecordId
            from migration_failed_records f
            where f.run_id = #{runId} and f.is_active = true
            group by f.error_category, f.error_column, f.error_message, f.destination_table
            order by count(*) desc
            limit #{limit}
            """)
    List<FailureReportRes.FailureDetailRes> failureDetails(Long runId, int limit);

    /** The failed queue's shape: totals by status and kind, in one round trip. */
    @Select("""
            select count(*)                                                as total,
                   count(*) filter (where f.failure_kind = 'DEPENDENCY')   as dependencies,
                   count(*) filter (where f.status = 'OPEN')               as open,
                   count(*) filter (where f.status = 'RESOLVED')           as resolved,
                   count(*) filter (where f.status = 'DISCARDED')          as discarded,
                   count(*) filter (where f.corrected_payload is not null) as corrected,
                   count(*) filter (where f.retry_count > 1)               as multipleAttempts,
                   coalesce(sum(f.retry_count), 0)                         as retryAttempts
            from migration_failed_records f
            where f.run_id = #{runId} and f.is_active = true
            """)
    FailureReportRes.FailureTotalsRes failureTotals(Long runId);

    @Select("""
            select coalesce(u.username, 'unknown')                        as actorName,
                   count(*) filter (where e.event_type in ('CORRECTED', 'IMPORTED')) as corrections,
                   count(*) filter (where e.event_type = 'RETRIED')       as retries,
                   count(*) filter (where e.event_type = 'RESOLVED')      as resolutions,
                   count(*) filter (where e.event_type = 'DISCARDED')     as discards,
                   max(e.created_date)                                    as lastActionAt
            from migration_record_events e
            left join users u on u.id = e.created_by
            where e.run_id = #{runId}
            group by coalesce(u.username, 'unknown')
            order by count(*) desc
            """)
    List<RetryReportRes.ActorRes> retryActors(Long runId);

    /** What was abandoned and why - the reasons given at the time, grouped. */
    @Select("""
            select f.discard_reason    as reason,
                   count(*)            as records,
                   f.destination_table as destinationTable
            from migration_failed_records f
            where f.run_id = #{runId} and f.is_active = true
              and f.status = 'DISCARDED'
            group by f.discard_reason, f.destination_table
            order by count(*) desc
            """)
    List<RetryReportRes.DiscardRes> discards(Long runId);
}
