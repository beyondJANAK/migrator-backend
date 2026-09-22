package com.migrator.app.mapper.profile;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.core.dto.res.DropdownRes;
import com.migrator.app.dto.res.profile.ProfileRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Optional;

@Mapper
public interface ProfileMapper {

    String PROFILE_SELECT = """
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
                   p.destination_connection_id as destinationConnectionId,
                   dc.name                     as destinationConnectionName,
                   coalesce(dc.production, false) as destinationProduction,
                   p.status                    as status,
                   p.version                   as version,
                   p.key_strategy              as keyStrategy,
                   p.approval_required         as approvalRequired,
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
            left join db_connections dc on dc.id = p.destination_connection_id and dc.is_active = true
            """;

    @Select(PROFILE_SELECT + """
            where p.project_id = #{projectId}
              and p.is_active = true
              and (#{status} = '' or p.status = #{status})
              and (cast(#{connectionId, jdbcType=BIGINT} as bigint) is null
                   or p.source_connection_id = #{connectionId, jdbcType=BIGINT}
                   or p.destination_connection_id = #{connectionId, jdbcType=BIGINT})
              and (#{searchValue} = '' or p.name ilike '%' || #{searchValue} || '%'
                                      or p.code ilike '%' || #{searchValue} || '%'
                                      or p.description ilike '%' || #{searchValue} || '%')
              -- Assignment, not reachability of the two connections: a profile routinely reads
              -- one database and writes another, so requiring both would hide exactly the
              -- pipelines somebody is assigned to run.
              and (#{seesAll} = true
                   or exists (select 1 from profile_members pm
                               where pm.user_id = #{userId} and pm.profile_id = p.id
                                 and pm.is_active = true))
            order by p.name
            """)
    Page<ProfileRes> getProfiles(Long projectId, String status, Long connectionId, String searchValue, Long userId, boolean seesAll, Page<ProfileRes> page);

    /** Runnable profiles, for the migration launcher in slice 7/8. Draft and retired ones are out. */
    @Select("""
            select p.id as id, p.name as name
            from migration_profiles p
            where p.project_id = #{projectId}
              and p.is_active = true
              and p.status = 'ACTIVE'
            order by p.name
            """)
    List<DropdownRes> getProfileOptions(Long projectId);

    @Select("""
            select u.id as id, u.username as name
            from profile_members pm
            join users u on u.id = pm.user_id
            where pm.profile_id = #{profileId} and pm.is_active = true
            order by u.username
            """)
    List<DropdownRes> getProfileMembers(Long profileId);

    @Select(PROFILE_SELECT + " where p.id = #{id} and p.is_active = true")
    Optional<ProfileRes> getProfileById(Long id);
}
