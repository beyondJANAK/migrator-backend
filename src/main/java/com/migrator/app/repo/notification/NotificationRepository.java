package com.migrator.app.repo.notification;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.notification.Notification;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * The notification rows, and the three writes the bell performs.
 *
 * <p>Every query here takes the user id and every one of them uses it in the predicate - including
 * the ones that also take explicit row ids. That is not redundancy: {@code markRead} is handed ids
 * straight from a request body, and without the user clause it would mark somebody else's
 * notifications read for them on request. The id says which row, the user id says whose.</p>
 */
@Repository
public interface NotificationRepository extends GenericRepo<Notification, Long> {

    /** What the bell shows. Dismissed rows are excluded; read ones are not. */
    @Query(value = """
            select count(*) from notifications n
            where n.user_id = ?1 and n.is_active = true and n.read_at is null
    """, nativeQuery = true)
    long countUnread(Long userId);

    /**
     * Marks the named rows read, if they belong to this user and are not already read.
     *
     * <p>The {@code read_at is null} clause is what makes "when did they first see it" survive a
     * second click. Without it, re-marking a read notification would move its timestamp forward to
     * whenever the list was last opened, which is not when they saw it.</p>
     */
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

    /**
     * Dismisses one notification - the inherited soft delete, scoped to its owner.
     *
     * <p>Soft rather than hard, because the row is the record that the user was told. That is the
     * fact somebody is checking when they ask why a failed production migration sat unattended, and
     * a delete would remove exactly the evidence that answers it.</p>
     */
    @Modifying
    @Query(value = """
            update notifications set is_active = false, modified_date = now()
            where user_id = ?1 and id = ?2 and is_active = true
    """, nativeQuery = true)
    int dismiss(Long userId, Long id);
}
