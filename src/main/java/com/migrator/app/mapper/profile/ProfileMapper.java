package com.migrator.app.mapper.profile;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.core.dto.res.DropdownRes;
import com.migrator.app.dto.res.profile.ProfileRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ProfileMapper {

    /**
     * A project's migration profiles, filtered to what the caller may reach.
     *
     * <p>The connections are joined with <b>left</b> joins, which is what lets a profile whose
     * source or destination has since been deleted still appear - with a null name the screen can
     * flag - instead of dropping silently out of the list. The reach check is written to match:
     * where a connection row exists the caller's membership must cover its environment, and where
     * it does not there is no environment left to leak.</p>
     *
     * <p>The two counts are correlated subqueries rather than joins so a profile with no tables
     * still returns one row with zero, which a {@code group by} over a join would not give.</p>
     */
    @Select("""
            select p.id                        as id,
                   p.project_id                as projectId,
                   p.code                      as code,
                   p.name                      as name,
                   p.description               as description,
                   p.source_kind               as sourceKind,
                   p.source_connection_id      as sourceConnectionId,
                   p.excel_source_id           as excelSourceId,
                   x.file_name                 as excelFileName,
                   sc.name                     as sourceConnectionName,
                   se.name                     as sourceEnvironmentName,
                   p.destination_connection_id as destinationConnectionId,
                   dc.name                     as destinationConnectionName,
                   de.name                     as destinationEnvironmentName,
                   coalesce(de.production, false) as destinationProduction,
                   p.status                    as status,
                   p.version                   as version,
                   p.key_strategy              as keyStrategy,
                   p.batch_size                as batchSize,
                   p.max_retries               as maxRetries,
                   p.retry_delay_seconds       as retryDelaySeconds,
                   (select count(*) from profile_table_mappings m
                     where m.profile_id = p.id and m.is_active = true)     as tableCount,
                   (select count(*) from profile_table_mappings m
                     where m.profile_id = p.id and m.is_active = true
                       and m.included = true)                             as includedTableCount
            from migration_profiles p
            left join excel_sources x on x.id = p.excel_source_id and x.is_active = true
            left join db_connections sc on sc.id = p.source_connection_id and sc.is_active = true
            left join environments se on se.id = sc.environment_id
            left join db_connections dc on dc.id = p.destination_connection_id and dc.is_active = true
            left join environments de on de.id = dc.environment_id
            where p.project_id = #{projectId}
              and p.is_active = true
              and (#{status} = '' or p.status = #{status})
              and (cast(#{connectionId, jdbcType=BIGINT} as bigint) is null
                   or p.source_connection_id = #{connectionId, jdbcType=BIGINT}
                   or p.destination_connection_id = #{connectionId, jdbcType=BIGINT})
              and (#{searchValue} = '' or p.name ilike '%' || #{searchValue} || '%'
                                      or p.code ilike '%' || #{searchValue} || '%'
                                      or p.description ilike '%' || #{searchValue} || '%')
              and (#{seesAll} = true
                   or ((sc.id is null
                        or exists (select 1 from project_members pm
                                    where pm.user_id = #{userId}
                                      and pm.project_id = p.project_id
                                      and pm.is_active = true
                                      and (pm.environment_id is null
                                           or pm.environment_id = sc.environment_id)))
                   and (dc.id is null
                        or exists (select 1 from project_members pm
                                    where pm.user_id = #{userId}
                                      and pm.project_id = p.project_id
                                      and pm.is_active = true
                                      and (pm.environment_id is null
                                           or pm.environment_id = dc.environment_id)))))
            order by p.name
            """)
    Page<ProfileRes> getProfiles(@Param("projectId") Long projectId,
                                 @Param("status") String status,
                                 @Param("connectionId") Long connectionId,
                                 @Param("searchValue") String searchValue,
                                 @Param("userId") Long userId,
                                 @Param("seesAll") boolean seesAll,
                                 Page<ProfileRes> page);

    /** Runnable profiles, for the migration launcher in slice 7/8. Draft and retired ones are out. */
    @Select("""
            select p.id as id, p.name as name
            from migration_profiles p
            where p.project_id = #{projectId}
              and p.is_active = true
              and p.status = 'ACTIVE'
            order by p.name
            """)
    List<DropdownRes> getProfileOptions(@Param("projectId") Long projectId);
}
