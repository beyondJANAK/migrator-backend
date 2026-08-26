package com.migrator.app.mapper.environment;

import com.migrator.app.core.dto.res.DropdownRes;
import com.migrator.app.dto.res.environment.EnvironmentPickRes;
import com.migrator.app.dto.res.environment.EnvironmentRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import java.util.List;

@Mapper
public interface EnvironmentMapper {

    /**
     * A project's environments, filtered to what the caller may see.
     *
     * <p>The visibility branch lives in SQL so this stays one query: a caller assigned to the whole
     * project (or administering projects app-wide) sees every environment, while a member assigned
     * to particular environments sees only those. Disabled environments are returned - the screen greys them out rather than
     * hiding them, since hiding one would look identical to it having been deleted.</p>
     */
    @Select("""
            select e.id            as id,
                   e.project_id    as projectId,
                   e.code          as code,
                   e.name          as name,
                   e.description   as description,
                   e.display_order as displayOrder,
                   e.enabled       as enabled,
                   e.production    as production,
                   (select count(distinct pm.user_id) from project_members pm
                     where pm.environment_id = e.id and pm.is_active = true) as memberCount
            from environments e
            where e.project_id = #{projectId}
              and e.is_active = true
              and (#{seesAll} = true
                   or exists (select 1 from project_members pm
                               where pm.user_id = #{userId}
                                 and pm.environment_id = e.id
                                 and pm.is_active = true))
            order by e.display_order, e.name
            """)
    List<EnvironmentRes> getEnvironments(@Param("projectId") Long projectId,
                                         @Param("userId") Long userId,
                                         @Param("seesAll") boolean seesAll);

    /** Enabled environments as id/name pairs, for connection and migration pickers. */
    @Select("""
            select e.id as id, e.name as name
            from environments e
            where e.project_id = #{projectId}
              and e.is_active = true
              and e.enabled = true
            order by e.display_order, e.name
            """)
    List<DropdownRes> getEnvironmentOptions(@Param("projectId") Long projectId);

    @Select("""
            select e.id            as id,
                   e.code          as code,
                   e.name          as name,
                   e.production    as production,
                   (select count(*) from db_connections c
                     where c.environment_id = e.id and c.is_active = true) as connectionCount
            from environments e
            where e.project_id = #{projectId}
              and e.is_active = true
              and e.enabled = true
              and (#{searchValue} = '' or e.name ilike '%' || #{searchValue} || '%'
                                       or e.code ilike '%' || #{searchValue} || '%')
              and (#{seesAll} = true
                   or exists (select 1 from project_members pm
                               where pm.user_id = #{userId}
                                 and pm.project_id = e.project_id
                                 and pm.is_active = true
                                 and (pm.environment_id is null or pm.environment_id = e.id)))
            order by e.display_order, e.name
            """)
    Page<EnvironmentPickRes> pickEnvironments(@Param("projectId") Long projectId,
                                              @Param("userId") Long userId,
                                              @Param("seesAll") boolean seesAll,
                                              @Param("searchValue") String searchValue,
                                              Page<EnvironmentPickRes> page);
}
