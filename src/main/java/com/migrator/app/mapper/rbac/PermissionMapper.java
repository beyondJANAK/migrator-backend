package com.migrator.app.mapper.rbac;

import com.migrator.app.dto.res.rbac.PermissionGrant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface PermissionMapper {

    /**
     * Everything a set of roles grants, on modules of either scope. Roles are app-wide, so there is
     * no scope filter: a PROJECT-scope grant is real everywhere the holder is a member, and it is
     * membership - not this query - that decides where that is.
     */
    @Select("""
            select distinct m.code    as moduleCode,
                   m.scope   as scope,
                   rp.action as action
            from role_permissions rp
            join app_modules m on m.id = rp.module_id and m.is_active = true
            join user_roles ur on ur.role_id = rp.role_id and ur.is_active = true
            where rp.is_active = true
              and ur.user_id = #{userId}
            """)
    List<PermissionGrant> findGrants(Long userId);
}
