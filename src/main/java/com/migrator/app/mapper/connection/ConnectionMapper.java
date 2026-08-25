package com.migrator.app.mapper.connection;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.core.dto.res.DropdownRes;
import com.migrator.app.dto.res.connection.ConnectionRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ConnectionMapper {

    /**
     * A project's connections, filtered to the environments the caller may work in.
     *
     * <p>Three filters, all inside the SQL so this stays one query: the optional environment the
     * screen is filtering by, the search box, and - the one that matters for safety - the caller's
     * own reach. A member assigned to QA only never sees Production's connection rows, let alone
     * their hostnames. {@code seesAll} is true for whoever administers projects app-wide.</p>
     *
     * <p>No password column is selected. It is not omitted from the DTO alone; it never leaves the
     * database on this path at all.</p>
     */
    @Select("""
            select c.id             as id,
                   c.project_id     as projectId,
                   c.environment_id as environmentId,
                   e.name           as environmentName,
                   c.code           as code,
                   c.name           as name,
                   c.description    as description,
                   c.host           as host,
                   c.port           as port,
                   c.database_name  as databaseName,
                   c.schema_name    as schemaName,
                   c.username       as username,
                   c.ssl_enabled    as sslEnabled,
                   c.enabled        as enabled,
                   c.access_mode    as accessMode,
                   e.production     as production
            from db_connections c
            join environments e on e.id = c.environment_id and e.is_active = true
            where c.project_id = #{projectId}
              and c.is_active = true
              and (cast(#{environmentId, jdbcType=BIGINT} as bigint) is null
                   or c.environment_id = #{environmentId, jdbcType=BIGINT})
              and (#{searchValue} = '' or c.name ilike '%' || #{searchValue} || '%'
                                      or c.code ilike '%' || #{searchValue} || '%'
                                      or c.host ilike '%' || #{searchValue} || '%'
                                      or c.database_name ilike '%' || #{searchValue} || '%')
              and (#{seesAll} = true
                   or exists (select 1 from project_members pm
                               where pm.user_id = #{userId}
                                 and pm.project_id = c.project_id
                                 and pm.is_active = true
                                 and (pm.environment_id is null or pm.environment_id = c.environment_id)))
            order by e.display_order, c.name
            """)
    Page<ConnectionRes> getConnections(@Param("projectId") Long projectId,
                                       @Param("environmentId") Long environmentId,
                                       @Param("searchValue") String searchValue,
                                       @Param("userId") Long userId,
                                       @Param("seesAll") boolean seesAll,
                                       Page<ConnectionRes> page);

    /** Enabled connections in one environment, for the migration profile pickers (slice 5). */
    @Select("""
            select c.id as id, c.name as name
            from db_connections c
            where c.environment_id = #{environmentId}
              and c.is_active = true
              and c.enabled = true
            order by c.name
            """)
    List<DropdownRes> getConnectionOptions(@Param("environmentId") Long environmentId);
}
