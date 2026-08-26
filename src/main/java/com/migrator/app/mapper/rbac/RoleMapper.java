package com.migrator.app.mapper.rbac;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.dto.res.rbac.RoleRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface RoleMapper {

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
    Page<RoleRes> getRoles(@Param("searchValue") String searchValue, Page<RoleRes> page);
}
