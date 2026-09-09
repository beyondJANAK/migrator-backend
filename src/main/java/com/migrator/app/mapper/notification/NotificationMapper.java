package com.migrator.app.mapper.notification;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.dto.res.notification.NotificationRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface NotificationMapper {

    @Select("""
            select n.id                as id,
                   n.template_name     as templateName,
                   n.severity          as severity,
                   n.title             as title,
                   n.body              as body,
                   n.project_id        as projectId,
                   p.name              as projectName,
                   n.run_id            as runId,
                   n.created_date      as createdDate,
                   n.read_at           as readAt
            from notifications n
            left join projects p on p.id = n.project_id
            where n.user_id = #{userId}
              and n.is_active = true
              and (#{unreadOnly} = false or n.read_at is null)
              and (#{severity} = '' or n.severity = #{severity})
              and (#{searchValue} = ''
                   or n.title ilike '%' || #{searchValue} || '%'
                   or n.body ilike '%' || #{searchValue} || '%')
            order by n.id desc
            """)
    Page<NotificationRes> getNotifications(Long userId, boolean unreadOnly, String severity, String searchValue, Page<NotificationRes> page);

    @Select("""
            select n.id                as id,
                   n.template_name     as templateName,
                   n.severity          as severity,
                   n.title             as title,
                   n.body              as body,
                   n.project_id        as projectId,
                   p.name              as projectName,
                   n.run_id            as runId,
                   n.created_date      as createdDate,
                   n.read_at           as readAt
            from notifications n
            left join projects p on p.id = n.project_id
            where n.user_id = #{userId}
              and n.is_active = true
            order by n.id desc
            limit #{limit}
            """)
    List<NotificationRes> getLatest(Long userId, int limit);
}
