package com.migrator.app.mapper.connection;

import com.migrator.app.dto.res.connection.ConnectionCheckRes;
import com.migrator.app.dto.res.connection.ConnectionHealthRes;
import com.migrator.app.dto.res.connection.ConnectionTestRes;
import com.migrator.app.entity.connection.DbConnection;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import java.util.List;
import java.util.Optional;

@Mapper
public interface ConnectionCheckMapper {
    @Insert("""
            insert into connection_checks(connection_id, reachable, elapsed_ms, trigger_kind, message, checked_by)
            values (#{connectionId}, #{result.reachable}, #{result.elapsedMs}, #{triggerKind}, #{message}, #{userId})
            """)
    void record(Long connectionId, ConnectionTestRes result, String triggerKind, String message, Long userId);

    @Select("""
            select h.id, h.checked_at, h.reachable, h.elapsed_ms, h.trigger_kind, h.message,
                   u.username as checkedByName
            from connection_checks h left join users u on u.id = h.checked_by
            where h.connection_id = #{connectionId} order by h.id desc limit 50
            """)
    List<ConnectionCheckRes> recent(Long connectionId);

    @Select("""
            select count(*) as checks, count(*) filter (where not reachable) as failures,
                   round(100.0 * count(*) filter (where reachable) / nullif(count(*), 0), 1) as availabilityPercent,
                   avg(elapsed_ms) filter (where reachable) as averageLatencyMs,
                   max(checked_at) as lastCheckedAt
            from connection_checks where connection_id = #{connectionId}
              and checked_at >= current_timestamp - interval '24 hours' and trigger_kind <> 'FORM_TEST'
            """)
    ConnectionHealthRes summary(Long connectionId);

    @Select("""
            select c.* from db_connections c
            join environments e on e.id = c.environment_id join projects p on p.id = c.project_id
            where c.id = #{id} and c.enabled and c.is_active and e.enabled and e.is_active
              and p.is_active and p.status = 'ACTIVE'
            """)
    Optional<DbConnection> eligible(Long id);

    @Select("""
            select c.id from db_connections c
            join environments e on e.id = c.environment_id join projects p on p.id = c.project_id
            where c.id > #{afterId} and c.enabled and c.is_active and e.enabled and e.is_active
              and p.is_active and p.status = 'ACTIVE'
            order by c.id limit 50
            """)
    List<Long> nextBatch(long afterId);

    @Delete("""
            delete from connection_checks where id in (
                select id from connection_checks where checked_at < current_timestamp - (#{days} * interval '1 day')
                order by checked_at limit 10000
            )
            """)
    int purge(int days);
}
