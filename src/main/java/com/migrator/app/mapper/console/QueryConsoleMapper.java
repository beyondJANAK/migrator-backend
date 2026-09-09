package com.migrator.app.mapper.console;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.dto.res.console.QueryHistoryRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface QueryConsoleMapper {

    @Select("""
            select h.id              as id,
                   h.connection_id   as connectionId,
                   h.connection_name as connectionName,
                   h.statement_sql   as statementSql,
                   h.kind            as kind,
                   h.succeeded       as succeeded,
                   h.row_count       as rowCount,
                   h.elapsed_ms      as elapsedMs,
                   h.error_message   as errorMessage,
                   h.created_date    as executedAt
            from query_history h
            where h.project_id = #{projectId}
              and h.user_id = #{userId}
              and h.is_active = true
              and (cast(#{connectionId, jdbcType=BIGINT} as bigint) is null
                   or h.connection_id = #{connectionId, jdbcType=BIGINT})
              and (#{failedOnly} = false or h.succeeded = false)
              and (#{searchValue} = '' or h.statement_sql ilike '%' || #{searchValue} || '%')
            order by h.created_date desc, h.id desc
            """)
    Page<QueryHistoryRes> getHistory(Long projectId, Long userId, Long connectionId, boolean failedOnly, String searchValue, Page<QueryHistoryRes> page);
}
