package com.migrator.app.mapper.account;

import com.migrator.app.core.mybatis.JsonTypeHandler;
import com.migrator.app.core.mybatis.ModuleListTypeHandler;
import com.migrator.app.dto.res.init.CurrentUserRes;
import com.migrator.app.dto.res.init.InitRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;

import java.util.Optional;

@Mapper
public interface InitMapper {
    @Select("""
            select jsonb_build_object(
                       'id', u.id, 'username', u.username, 'email', u.email,
                       'systemRoles', coalesce((
                           select jsonb_agg(r.name order by r.name)
                           from roles r where exists (
                               select 1 from user_roles ur where ur.user_id = u.id
                                 and ur.role_id = r.id and ur.is_active = true)
                       ), '[]'::jsonb)) as "current_user",
                   coalesce((
                       select jsonb_agg(jsonb_build_object(
                           'code', m.code, 'name', m.name, 'route', m.route, 'icon', m.icon,
                           'parentCode', m.parent_code, 'scope', m.scope,
                           'displayOrder', m.display_order, 'permissions', grants.actions)
                           order by m.scope, m.display_order, m.code)
                       from app_modules m
                       join lateral (
                           select jsonb_agg(distinct rp.action order by rp.action) as actions
                           from role_permissions rp
                           join user_roles ur on ur.role_id = rp.role_id and ur.is_active = true
                           where ur.user_id = u.id and rp.module_id = m.id and rp.is_active = true
                       ) grants on grants.actions is not null
                       where m.is_active = true
                   ), '[]'::jsonb) as modules
            from users u where u.id = #{userId} and u.is_active = true
            """)
    @Results({
            @Result(column = "current_user", property = "user", javaType = CurrentUserRes.class, typeHandler = JsonTypeHandler.class),
            @Result(column = "modules", property = "modules", typeHandler = ModuleListTypeHandler.class)
    })
    Optional<InitRes> getInit(Long userId);
}
