package com.migrator.app.mapper.audit;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.dto.res.audit.AuditFieldChangeRes;
import com.migrator.app.dto.res.audit.AuditLogRes;
import com.migrator.app.dto.res.audit.AuditOptionRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Mapper
public interface AuditMapper {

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
            where (#{tableName} = '' or a.table_name = #{tableName})
              and (#{action} = '' or a.action = #{action})
              and (#{actionBy} = '' or a.action_by = #{actionBy})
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
    Page<AuditLogRes> getAuditLogs(
            String tableName, String action, String actionBy, String referenceId,
            LocalDate fromDate, LocalDate toDate, String searchValue, Page<AuditLogRes> page
    );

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
    Optional<AuditLogRes> getAuditLog(Long id);

    @Select("""
            select change.key            as field,
                   a.row_data ->> change.key as oldValue,
                   change.value          as newValue
            from audit_logs a
            cross join lateral jsonb_each_text(coalesce(a.changed_fields, '{}'::jsonb)) as change
            where a.id = #{id}
            order by change.key
            """)
    List<AuditFieldChangeRes> getFieldChanges(Long id);

    @Select("""
            select jsonb_pretty(coalesce(a.row_data, a.new_data))
            from audit_logs a
            where a.id = #{id}
            """)
    String getSnapshot(Long id);

    @Select("""
            select distinct a.table_name as id, a.table_name as name
            from audit_logs a
            order by name
            """)
    List<AuditOptionRes> getAuditedTables();

    // Searching the resolved name rather than u.username keeps SYSTEM and deleted accounts findable.
    @Select("""
            select actor.id   as id,
                   actor.name as name
            from (
                select a.action_by                       as id,
                       coalesce(u.username, a.action_by) as name,
                       count(*)                          as uses
                from audit_logs a
                left join users u on a.action_by = cast(u.id as text)
                where a.action_by is not null
                group by a.action_by, u.username
            ) actor
            where (coalesce(#{searchValue}, '') = '' or actor.name ilike '%' || #{searchValue} || '%')
            order by actor.uses desc, actor.name
            """)
    Page<AuditOptionRes> getActors(String searchValue, Page<AuditOptionRes> page);
}
