package com.migrator.app.mapper.connection;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.core.dto.res.DropdownRes;
import com.migrator.app.dto.res.connection.ConnectionRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Optional;

@Mapper
public interface ConnectionMapper {

    @Select("""
            select c.id             as id,
                   c.project_id     as projectId,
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
                   c.production     as production
            from db_connections c
            where c.project_id = #{projectId}
              and c.is_active = true
              and (#{searchValue} = '' or c.name ilike '%' || #{searchValue} || '%'
                                      or c.code ilike '%' || #{searchValue} || '%'
                                      or c.host ilike '%' || #{searchValue} || '%'
                                      or c.database_name ilike '%' || #{searchValue} || '%')
              and (#{seesAll} = true
                   or exists (select 1 from project_members pm
                               where pm.user_id = #{userId}
                                 and pm.project_id = c.project_id
                                 and pm.is_active = true))
            order by c.name
            """)
    Page<ConnectionRes> getConnections(Long projectId, String searchValue, Long userId, boolean seesAll, Page<ConnectionRes> page);

    /** Enabled connections in the project, for the migration profile pickers. */
    @Select("""
            select c.id as id, c.name as name
            from db_connections c
            where c.project_id = #{projectId}
              and c.is_active = true
              and c.enabled = true
            order by c.name
            """)
    List<DropdownRes> getConnectionOptions(Long projectId);

    @Select("""
            select c.id, c.project_id, c.code, c.name, c.description, c.host, c.port,
                   c.database_name, c.schema_name, c.username, c.ssl_enabled, c.enabled,
                   c.access_mode, c.production
            from db_connections c
            where c.id = #{id} and c.is_active = true
            """)
    Optional<ConnectionRes> getConnectionById(Long id);
}
