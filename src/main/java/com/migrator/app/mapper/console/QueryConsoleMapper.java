package com.migrator.app.mapper.console;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.dto.res.console.QueryHistoryRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface QueryConsoleMapper {

    /**
     * The caller's own console history in one project, newest first.
     *
     * <p>Scoped to {@code userId} in the query itself rather than by a check afterwards: history is
     * private, and the only way to be sure a filter cannot be got around is for it to be part of
     * the query that fetches the rows.</p>
     */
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
    Page<QueryHistoryRes> getHistory(@Param("projectId") Long projectId,
                                     @Param("userId") Long userId,
                                     @Param("connectionId") Long connectionId,
                                     @Param("failedOnly") boolean failedOnly,
                                     @Param("searchValue") String searchValue,
                                     Page<QueryHistoryRes> page);
}
