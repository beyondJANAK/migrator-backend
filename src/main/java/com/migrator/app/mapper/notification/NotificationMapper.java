package com.migrator.app.mapper.notification;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.migrator.app.dto.res.notification.NotificationRes;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * A user's own notifications (Project_Requirement.md §21).
 *
 * <h3>There is no access predicate here, and that is the point</h3>
 * <p>Every other list in this application scopes to the projects the caller can reach. This one
 * scopes to {@code n.user_id = #{userId}} instead, because a notification is addressed rather than
 * discovered: the fan-out already decided who each row is for, and the only question left is whether
 * you are that person. A project predicate on top would be a second, differently-shaped answer to a
 * question already settled — and it would quietly hide notifications about a project somebody has
 * since been removed from, which are exactly the ones they still need to have seen.</p>
 *
 * <p>{@code userId} always comes from the session, never from the request. Nothing in the filter
 * DTO can influence it.</p>
 */
@Mapper
public interface NotificationMapper {

    /**
     * The list, newest first.
     *
     * <p>The project name is joined for display and is the one field allowed to change after the
     * fact: it labels a link rather than describing the event, so a renamed project should read by
     * its new name. Everything the notification actually <em>says</em> comes off the row.</p>
     *
     * <p>Ordered by id rather than {@code created_date}. Two notifications written in the same
     * millisecond by one fan-out are common — a run's failure notifies several people at once — and
     * a timestamp sort would leave their order to chance, which makes paging drop and repeat rows.</p>
     */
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
    Page<NotificationRes> getNotifications(@Param("userId") Long userId,
                                           @Param("unreadOnly") boolean unreadOnly,
                                           @Param("severity") String severity,
                                           @Param("searchValue") String searchValue,
                                           Page<NotificationRes> page);

    /**
     * The most recent few, for the bell's dropdown.
     *
     * <p>Read ones included. A bell that listed only unread items would empty itself the moment
     * somebody opened it, so the one click that acknowledges the news also erases it.</p>
     */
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
    List<NotificationRes> getLatest(@Param("userId") Long userId, @Param("limit") int limit);
}
