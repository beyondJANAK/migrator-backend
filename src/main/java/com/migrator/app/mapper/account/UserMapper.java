package com.migrator.app.mapper.account;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.dto.res.account.UserRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserMapper {

    @Select("""
            select u.id                        as id,
                   u.username                  as username,
                   u.email                     as email,
                   u.is_active                 as isActive,
                   string_agg(r.name, ',' order by r.name) as systemRoles
            from users u
            left join user_roles ur on ur.user_id = u.id and ur.project_id is null and ur.is_active = true
            left join roles r on r.id = ur.role_id and r.is_active = true
            where (#{searchValue} = '' or u.username ilike '%' || #{searchValue} || '%'
                                       or u.email ilike '%' || #{searchValue} || '%')
              and (cast(#{isActive} as boolean) is null or u.is_active = #{isActive})
            group by u.id, u.username, u.email, u.is_active
            order by u.username
            """)
    Page<UserRes> getUsers(@Param("searchValue") String searchValue, @Param("isActive") Boolean isActive, Page<UserRes> page);
}
