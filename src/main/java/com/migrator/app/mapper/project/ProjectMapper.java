package com.migrator.app.mapper.project;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.core.dto.res.DropdownRes;
import com.migrator.app.dto.res.project.ProjectMemberRow;
import com.migrator.app.dto.res.project.ProjectPickRes;
import com.migrator.app.dto.res.project.ProjectRes;
import com.migrator.app.dto.res.project.UserRoleRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ProjectMapper {

    /**
     * Project list. The member and environment counts are correlated subqueries rather than joins,
     * so the page's row count stays the project count however many of each a project has.
     */
    @Select("""
            select p.id            as id,
                   p.code          as code,
                   p.name          as name,
                   p.description   as description,
                   p.status        as status,
                   p.batch_size    as batchSize,
                   p.stop_on_error as stopOnError,
                   p.is_active     as isActive,
                   (select count(distinct pm.user_id) from project_members pm
                     where pm.project_id = p.id and pm.is_active = true) as memberCount,
                   (select count(*) from environments e
                     where e.project_id = p.id and e.is_active = true)   as environmentCount
            from projects p
            where p.is_active = true
              and (#{searchValue} = '' or p.name ilike '%' || #{searchValue} || '%'
                                       or p.code ilike '%' || #{searchValue} || '%')
              and (#{status} = '' or p.status = #{status})
              -- The access rule, and the one this query was missing entirely: an administrator sees
              -- every project, anybody else sees the ones they were assigned to or created. Without
              -- it, the Projects screen listed the whole installation to every signed-in user —
              -- names, codes and member counts of projects they cannot open.
              and (#{isAdmin} = true
                   or p.created_by = #{userId}
                   or exists (select 1 from project_members pm
                               where pm.user_id = #{userId} and pm.project_id = p.id
                                 and pm.is_active = true))
            order by p.name
            """)
    Page<ProjectRes> getProjects(@Param("searchValue") String searchValue, @Param("status") String status,
                                 @Param("userId") Long userId,
                                 @Param("isAdmin") boolean isAdmin,
                                 Page<ProjectRes> page);

    /**
     * Everyone assigned to one project, one row per environment they may work in (a single row
     * with a null environment id means the whole project). Ordered so the service can group
     * without sorting again.
     */
    @Select("""
            select u.id       as userId,
                   u.username as username,
                   u.email    as email,
                   pm.environment_id as environmentId,
                   e.name     as environmentName
            from project_members pm
            join users u on u.id = pm.user_id and u.is_active = true
            left join environments e on e.id = pm.environment_id and e.is_active = true
            where pm.project_id = #{projectId}
              and pm.is_active = true
            order by u.username, e.display_order, e.name
            """)
    List<ProjectMemberRow> getMembers(@Param("projectId") Long projectId);

    /**
     * Role names held by the project's members. Separate from {@link #getMembers} on purpose:
     * joining roles into that query would multiply every environment row by every role.
     */
    @Select("""
            select distinct ur.user_id as userId, r.name as roleName
            from project_members pm
            join user_roles ur on ur.user_id = pm.user_id and ur.is_active = true
            join roles r on r.id = ur.role_id and r.is_active = true
            where pm.project_id = #{projectId}
              and pm.is_active = true
            order by r.name
            """)
    List<UserRoleRow> getMemberRoles(@Param("projectId") Long projectId);

    /** Distinct members of one project, for the detail response. */
    @Select("""
            select count(distinct pm.user_id) from project_members pm
            where pm.project_id = #{projectId} and pm.is_active = true
            """)
    long countMembers(@Param("projectId") Long projectId);

    /**
     * Projects the user may open, for the init payload - id and name only, never a full row.
     *
     * <p>The branch lives in SQL so this stays one query: a caller holding {@code PROJECTS:VIEW} at
     * system level (an administrator) sees every live project, anyone else sees only the ones they
     * are a member of. Archived projects are excluded - they are reachable from the Projects
     * screen, not from the working navigation.</p>
     */
    @Select("""
            select p.id as id, p.name as name
            from projects p
            where p.is_active = true
              and p.status = 'ACTIVE'
              -- The system administrator sees every project; anybody else sees the ones they
              -- created or were assigned to. When the flag is true the user clauses are never
              -- evaluated, so an administrator's list costs no membership lookup.
              and (#{isAdmin} = true
                   or p.created_by = #{userId}
                   or exists (select 1 from project_members pm
                               where pm.user_id = #{userId} and pm.project_id = p.id and pm.is_active = true))
            order by p.name
            """)
    List<DropdownRes> getAccessibleProjects(@Param("userId") Long userId,
                                            @Param("isAdmin") boolean isAdmin);

    @Select("""
            select p.id          as id,
                   p.code        as code,
                   p.name        as name,
                   p.description as description,
                   (select count(*) from environments e
                     where e.project_id = p.id and e.is_active = true) as environmentCount
            from projects p
            where p.is_active = true
              and p.status = 'ACTIVE'
              and (#{searchValue} = '' or p.name ilike '%' || #{searchValue} || '%'
                                       or p.code ilike '%' || #{searchValue} || '%')
              -- The system administrator sees every project; anybody else sees the ones they
              -- created or were assigned to. When the flag is true the user clauses are never
              -- evaluated, so an administrator's list costs no membership lookup.
              and (#{isAdmin} = true
                   or p.created_by = #{userId}
                   or exists (select 1 from project_members pm
                               where pm.user_id = #{userId} and pm.project_id = p.id and pm.is_active = true))
            order by p.name
            """)
    Page<ProjectPickRes> pickProjects(@Param("userId") Long userId,
                                      @Param("isAdmin") boolean isAdmin,
                                      @Param("searchValue") String searchValue,
                                      Page<ProjectPickRes> page);
}
