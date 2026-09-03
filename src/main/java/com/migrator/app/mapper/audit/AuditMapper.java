package com.migrator.app.mapper.audit;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.dto.res.audit.AuditFieldChangeRes;
import com.migrator.app.dto.res.audit.AuditOptionRes;
import com.migrator.app.dto.res.audit.AuditLogRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/**
 * The audit trail (Project_Requirement.md §23).
 *
 * <h3>Why there is no project predicate</h3>
 * <p>Every cross-project list in this application scopes to what the caller can reach. This one does
 * not, and the reason is the module rather than an oversight: {@code AUDIT_LOGS} is SYSTEM-scoped in
 * {@code ModuleCode}, so granting {@code AUDIT_LOGS:VIEW} is an installation-wide grant by
 * definition. Most rows here have no project to scope to anyway — a role edit, a user deactivation,
 * a failed login belong to the installation, not to a project — so a project filter would either
 * drop them or invent an owner for them.</p>
 *
 * <p>That makes this a permission an administrator gives deliberately, to somebody who is meant to
 * see everything. It is the one screen in the application where that is the correct answer.</p>
 *
 * <h3>Resolving the actor</h3>
 * <p>{@code action_by} is {@code text} holding a user id or the literal {@code SYSTEM}. The join
 * therefore casts {@code users.id} <b>to text</b> rather than {@code action_by} to a number: casting
 * {@code 'SYSTEM'} to {@code bigint} aborts the entire query, and guarding that cast with a regex in
 * the same predicate does not reliably prevent it — the planner may evaluate the cast first, and
 * under a {@code group by} it does. This was found by running the query, not by reading it.</p>

 * <p>The join is deliberately <b>not</b> filtered on {@code is_active}: a trail that forgot who
 * somebody was the moment their account was closed would lose exactly the entries anybody goes
 * looking for.</p>
 */
@Mapper
public interface AuditMapper {

    /**
     * The trail, newest first.
     *
     * <p>The JSON payloads are not selected. They are whole rows, and a page of fifty would be
     * megabytes the list renders none of — {@code changedCount} and the field names are what a
     * reader scans, and both are cheap to derive from {@code changed_fields} without shipping it.</p>
     */
    @Select("""
            select a.id                                as id,
                   a.table_name                        as tableName,
                   a.reference_id                      as referenceId,
                   a.action                            as action,
                   a.action_by                         as actionBy,
                   coalesce(u.username, a.action_by)   as actionByName,
                   a.action_date                       as actionDate,
                   host(a.ip_address)                  as ipAddress,
                   a.application_name                  as applicationName,
                   (select cast(count(*) as int)
                      from jsonb_object_keys(coalesce(a.changed_fields, '{}'::jsonb)))
                                                       as changedCount,
                   (select string_agg(k, ', ' order by k)
                      from jsonb_object_keys(coalesce(a.changed_fields, '{}'::jsonb)) as k)
                                                       as changedFields
            from audit_logs a
            -- action_by holds a user id as text, or the literal 'SYSTEM'. The id is cast to text
            -- rather than the other way round: casting 'SYSTEM' to bigint aborts the whole query,
            -- and a regex guard beside the cast does not reliably prevent that - the planner is
            -- free to evaluate the cast before the guard, and with a GROUP BY it does.
            left join users u on a.action_by = cast(u.id as text)
            where (#{tableName} = '' or a.table_name = #{tableName})
              and (#{action} = '' or a.action = #{action})
              and (#{actionBy} = '' or a.action_by = #{actionBy})
              -- A reference id alone means nothing: id 7 exists in every table. It only narrows
              -- anything alongside the table it belongs to, so it is only applied with one.
              and (#{referenceId} = '' or #{tableName} = ''
                   or a.reference_id = #{referenceId})
              and (cast(#{fromDate} as date) is null or a.action_date >= #{fromDate})
              and (cast(#{toDate} as date) is null
                   or a.action_date < cast(#{toDate} as date) + 1)
              and (#{searchValue} = ''
                   or a.table_name ilike '%' || #{searchValue} || '%'
                   or a.reference_id ilike '%' || #{searchValue} || '%'
                   or u.username ilike '%' || #{searchValue} || '%'
                   or cast(a.changed_fields as text) ilike '%' || #{searchValue} || '%')
            order by a.id desc
            """)
    Page<AuditLogRes> getAuditLogs(@Param("tableName") String tableName,
                                   @Param("action") String action,
                                   @Param("actionBy") String actionBy,
                                   @Param("referenceId") String referenceId,
                                   @Param("fromDate") LocalDate fromDate,
                                   @Param("toDate") LocalDate toDate,
                                   @Param("searchValue") String searchValue,
                                   Page<AuditLogRes> page);

    /** One entry's header, for the detail view. Same shape as a list row, by one id. */
    @Select("""
            select a.id                                as id,
                   a.table_name                        as tableName,
                   a.reference_id                      as referenceId,
                   a.action                            as action,
                   a.action_by                         as actionBy,
                   coalesce(u.username, a.action_by)   as actionByName,
                   a.action_date                       as actionDate,
                   host(a.ip_address)                  as ipAddress,
                   a.application_name                  as applicationName,
                   (select cast(count(*) as int)
                      from jsonb_object_keys(coalesce(a.changed_fields, '{}'::jsonb)))
                                                       as changedCount,
                   (select string_agg(k, ', ' order by k)
                      from jsonb_object_keys(coalesce(a.changed_fields, '{}'::jsonb)) as k)
                                                       as changedFields
            from audit_logs a
            left join users u on a.action_by = cast(u.id as text)
            where a.id = #{id}
            """)
    AuditLogRes getAuditLog(@Param("id") Long id);

    /**
     * The fields an update changed, before and after.
     *
     * <p>Expanded here rather than in the browser. Postgres holds both objects already and walks
     * them in one pass, so the API can answer "what changed" instead of handing over the raw
     * material and letting every client write its own diff.</p>
     *
     * <p>Empty for anything but an UPDATE — {@code changed_fields} is only written on one.</p>
     */
    @Select("""
            select change.key            as field,
                   a.row_data ->> change.key as oldValue,
                   change.value          as newValue
            from audit_logs a
            cross join lateral jsonb_each_text(coalesce(a.changed_fields, '{}'::jsonb)) as change
            where a.id = #{id}
            order by change.key
            """)
    List<AuditFieldChangeRes> getFieldChanges(@Param("id") Long id);

    /**
     * The whole row, for the actions where "what changed" is not the question.
     *
     * <p>The new row on an insert, the old one on a delete, and the pre-change state on an update.
     * Returned as text so it crosses the wire once, formatted; {@code jsonb_pretty} rather than the
     * raw value because this is read by a person, and a two-hundred-key object on one line is not.</p>
     */
    @Select("""
            select jsonb_pretty(coalesce(a.row_data, a.new_data))
            from audit_logs a
            where a.id = #{id}
            """)
    String getSnapshot(@Param("id") Long id);

    /**
     * The tables that actually appear in the trail, for the screen's filter.
     *
     * <p>Read from the data rather than listed from {@code database/AuditLog.sql}, so a table added
     * to the trigger set shows up here without anybody remembering to edit a constant — and one that
     * has never been touched does not offer a filter that returns nothing.</p>
     */
    @Select("""
            select distinct a.table_name as id, a.table_name as name
            from audit_logs a
            order by name
            """)
    List<AuditOptionRes> getAuditedTables();

    /**
     * Everyone who appears in the trail, most active first.
     *
     * <p>Ordered by how much they did rather than alphabetically: the reason to filter by person is
     * usually that they have been busy, and the busiest few at the top is what makes that one click
     * instead of a scroll.</p>
     */
    @Select("""
            select a.action_by                       as id,
                   coalesce(u.username, a.action_by) as name
            from audit_logs a
            left join users u on a.action_by = cast(u.id as text)
            where a.action_by is not null
            group by a.action_by, u.username
            order by count(*) desc, name
            limit 50
            """)
    List<AuditOptionRes> getActors();
}
