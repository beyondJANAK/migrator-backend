package com.migrator.app.mapper.rbac;

import com.migrator.app.dto.res.rbac.PermissionGrant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * Grant resolution - a join across role_permissions and app_modules projected into a DTO, so it
 * belongs here rather than in a repository (BACKEND_PROJECT_PATTERN.md §11.3).
 */
@Mapper
public interface PermissionMapper {

    @Select("""
            select m.code    as moduleCode,
                   m.scope   as scope,
                   rp.action as action
            from role_permissions rp
            join app_modules m on m.id = rp.module_id and m.is_active = true
            where rp.is_active = true
              and m.scope = #{scope}
              and rp.role_id = any(string_to_array(#{roleIds}, ',')::bigint[])
            """)
    List<PermissionGrant> findGrants(@Param("roleIds") String roleIds, @Param("scope") String scope);
}
