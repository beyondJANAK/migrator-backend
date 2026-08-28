package com.migrator.app.mapper.report;

import com.migrator.app.dto.res.report.FailureReportRes;
import com.migrator.app.dto.res.report.RetryReportRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * The aggregates the reports are built from (Project_Requirement.md §18).
 *
 * <p>Every one of these groups in the database rather than in Java. That is not a micro-optimisation
 * - a run can hold fifty thousand failed records and a hundred thousand history events, and pulling
 * those into memory to count them would make generating a report cost more than the migration did.
 * The reports are all small; the tables behind them are not.</p>
 *
 * <p>Each query maps <b>straight into the report's own DTO</b>, as every other mapper in this
 * application does. The alternative - returning {@code Map<String, Object>} and unpacking it in the
 * service - was written first and was wrong: it moves the column names out of the query that
 * declares them and into a service that has to agree with it by hand, so renaming an alias fails at
 * runtime as a silent null rather than at compile time.</p>
 */
@Mapper
public interface ReportMapper {

    /**
     * Failure counts by category, for the failure report's headline.
     *
     * <p>The percentage is a window function over the same scan rather than a second query or a
     * division in Java: {@code sum(count(*)) over ()} is the run's total failures, so each row
     * carries its own share without anybody having to fetch the denominator separately and keep the
     * two consistent.</p>
     */
    @Select("""
            select f.error_category as category,
                   count(*)         as occurrences,
                   round(count(*) * 100.0 / sum(count(*)) over (), 2) as percentage
            from migration_failed_records f
            where f.run_id = #{runId} and f.is_active = true
            group by f.error_category
            order by count(*) desc
            """)
    List<FailureReportRes.CategoryCountRes> failuresByCategory(@Param("runId") Long runId);

    /**
     * Failure counts by destination table.
     *
     * <p>Separate from the category breakdown because they answer different questions. Categories
     * say what kind of problem it is; tables say whether it is one broken table or a problem spread
     * across the whole run - and the fix is different in each case.</p>
     */
    @Select("""
            select f.destination_table as destinationTable,
                   count(*)            as occurrences,
                   count(*) filter (where f.status = 'OPEN') as openOccurrences
            from migration_failed_records f
            where f.run_id = #{runId} and f.is_active = true
            group by f.destination_table
            order by count(*) desc
            """)
    List<FailureReportRes.TableCountRes> failuresByTable(@Param("runId") Long runId);

    /**
     * The distinct failures, most frequent first, each with one real example.
     *
     * <p>{@code min(f.id)} picks the example rather than a subquery per group: it is one column of
     * the same scan, and which of four thousand identical failures gets shown does not matter - only
     * that it is a real one somebody can go and open.</p>
     */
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
    List<FailureReportRes.FailureDetailRes> failureDetails(@Param("runId") Long runId,
                                                           @Param("limit") int limit);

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
    FailureReportRes.FailureTotalsRes failureTotals(@Param("runId") Long runId);

    /**
     * Who did what in the failed queue, from the append-only history (§18 "Retry Report").
     *
     * <p>The user join is deliberately not filtered on {@code is_active}: the report says who
     * corrected a record, and that does not stop being true when the account is deactivated.</p>
     */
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
    List<RetryReportRes.ActorRes> retryActors(@Param("runId") Long runId);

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
    List<RetryReportRes.DiscardRes> discards(@Param("runId") Long runId);
}
