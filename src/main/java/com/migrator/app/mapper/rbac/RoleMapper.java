package com.migrator.app.mapper.rbac;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.core.mybatis.ModulePermissionListTypeHandler;
import com.migrator.app.dto.res.rbac.AppModuleRes;
import com.migrator.app.dto.res.rbac.RoleRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.ResultMap;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Optional;

@Mapper
public interface RoleMapper {

    String ROLE_DETAIL = """
            select r.id, r.code, r.name, r.description, r.is_system as system, r.is_active as isActive,
                   coalesce((
                       select jsonb_agg(jsonb_build_object(
                           'moduleId', m.id, 'moduleCode', m.code, 'moduleName', m.name,
                           'actions', grants.actions) order by m.id)
                       from app_modules m
                       join lateral (
                           select jsonb_agg(distinct rp.action order by rp.action) as actions
                           from role_permissions rp
                           where rp.role_id = r.id and rp.module_id = m.id and rp.is_active = true
                       ) grants on grants.actions is not null
                       where m.is_active = true
                   ), '[]'::jsonb) as permissions
            from roles r
            """;

    @Select(ROLE_DETAIL + " where r.id = #{id}")
    @Results(id = "roleDetail", value = {
            @Result(column = "permissions", property = "permissions", typeHandler = ModulePermissionListTypeHandler.class)
    })
    Optional<RoleRes> getRoleById(Long id);

    @Select(ROLE_DETAIL + " where r.is_active = true order by r.id")
    @ResultMap("roleDetail")
    List<RoleRes> listRoles();

    @Select("""
            select r.id          as id,
                   r.code        as code,
                   r.name        as name,
                   r.description as description,
                   r.is_system   as system,
                   r.is_active   as isActive,
                   (select count(*) from role_permissions rp
                     where rp.role_id = r.id and rp.is_active = true)            as permissionCount,
                   (select count(distinct rp.module_id) from role_permissions rp
                     where rp.role_id = r.id and rp.is_active = true)            as moduleCount,
                   (select count(distinct ur.user_id) from user_roles ur
                     where ur.role_id = r.id and ur.is_active = true)            as userCount
            from roles r
            where r.is_active = true
              and (#{searchValue} = '' or r.name ilike '%' || #{searchValue} || '%'
                                       or r.code ilike '%' || #{searchValue} || '%'
                                       or r.description ilike '%' || #{searchValue} || '%')
            order by r.is_system desc, r.name
            """)
    Page<RoleRes> getRoles(String searchValue, Page<RoleRes> page);

    @Select("""
            select id, code, name, route, icon, scope, parent_code, display_order
            from app_modules where is_active = true order by scope, display_order
            """)
    List<AppModuleRes> getModules();
}
