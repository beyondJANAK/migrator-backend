package com.migrator.app.mapper.console;

import com.migrator.app.dto.res.console.QueryTabRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface QueryTabMapper {
    @Select("""
            select id, connection_id, title, content, display_order
            from query_tabs where user_id = #{userId} and project_id = #{projectId}
              and is_active = true order by display_order, id
            """)
    List<QueryTabRes> listTabs(Long userId, Long projectId);
}
