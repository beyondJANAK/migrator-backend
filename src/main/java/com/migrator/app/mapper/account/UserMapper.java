package com.migrator.app.mapper.account;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.core.dto.res.DropdownRes;
import com.migrator.app.dto.res.account.UserRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Optional;

@Mapper
public interface UserMapper {

    @Select("""
            select u.id                        as id,
                   u.username                  as username,
                   u.email                     as email,
                   u.is_active                 as isActive,
                   u.created_date              as createdDate,
                   u.modified_date             as modifiedDate,
                   string_agg(r.name, ',' order by r.name) as systemRoles,
                   count(distinct r.id)        as roleCount,
                   (select count(distinct pm.project_id) from project_members pm
                     where pm.user_id = u.id and pm.is_active = true) as projectCount
            from users u
            left join user_roles ur on ur.user_id = u.id and ur.is_active = true
            left join roles r on r.id = ur.role_id and r.is_active = true
            where (#{searchValue} = '' or u.username ilike '%' || #{searchValue} || '%'
                                       or u.email ilike '%' || #{searchValue} || '%')
              and (cast(#{isActive} as boolean) is null or u.is_active = #{isActive})
            group by u.id, u.username, u.email, u.is_active, u.created_date, u.modified_date
            order by u.username
            """)
    Page<UserRes> getUsers(String searchValue, Boolean isActive, Page<UserRes> page);

    /** Active users as id/name pairs, for pickers such as project member assignment. */
    @Select("""
            select u.id as id, u.username as name
            from users u
            where u.is_active = true
            order by u.username
            """)
    List<DropdownRes> getUserOptions();
    @Select("""
            select id, username, email, is_active as isActive from users where id = #{id}
            """)
    Optional<UserRes> getUserById(Long id);
}
