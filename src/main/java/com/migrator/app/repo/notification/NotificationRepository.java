package com.migrator.app.repo.notification;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.notification.Notification;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface NotificationRepository extends GenericRepo<Notification, Long> {

    /** What the bell shows. Dismissed rows are excluded; read ones are not. */
    @Query(value = """
            select count(*) from notifications n
            where n.user_id = ?1 and n.is_active = true and n.read_at is null
    """, nativeQuery = true)
    long countUnread(Long userId);

    @Modifying
    @Query(value = """
            update notifications set read_at = now(), modified_date = now()
            where user_id = ?1 and id in (?2) and read_at is null and is_active = true
    """, nativeQuery = true)
    int markRead(Long userId, List<Long> ids);

    @Modifying
    @Query(value = """
            update notifications set read_at = now(), modified_date = now()
            where user_id = ?1 and read_at is null and is_active = true
    """, nativeQuery = true)
    int markAllRead(Long userId);

    @Modifying
    @Query(value = """
            update notifications set is_active = false, modified_date = now()
            where user_id = ?1 and id = ?2 and is_active = true
    """, nativeQuery = true)
    int dismiss(Long userId, Long id);
}
