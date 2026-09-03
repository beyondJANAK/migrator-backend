package com.migrator.app.service.notification;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.res.PaginatedRes;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.handler.PaginatedResHandler;
import com.migrator.app.dto.req.notification.NotificationFilterReq;
import com.migrator.app.dto.res.notification.NotificationRes;
import com.migrator.app.dto.res.notification.NotificationSummaryRes;
import com.migrator.app.mapper.notification.NotificationMapper;
import com.migrator.app.repo.notification.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

/**
 * A user's own notifications (Project_Requirement.md §21).
 *
 * <h3>Not gated on a module permission, deliberately</h3>
 * <p>Every other read in this application asks {@code @RequiresPermission} first. This one does not,
 * because a notification is <b>addressed</b> rather than discovered: the row already names exactly
 * one person, and the only question is whether the caller is them. A {@code NOTIFICATIONS:VIEW}
 * grant on top would mean an administrator could revoke somebody's ability to be told that their
 * own migration failed, which is not a permission anybody wants to be able to grant.</p>
 *
 * <p>The user id comes from the session on every method here — never from a path variable, a body,
 * or a filter. That single rule is the whole of this service's authorization, so it is stated once
 * and applied without exception: {@link #userId()} is the only way any method below learns who is
 * asking.</p>
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    /** How many the bell's dropdown holds. A glance, not a page — the screen is the page. */
    private static final int BELL_SIZE = 8;

    private final NotificationMapper notificationMapper;
    private final NotificationRepository notificationRepository;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    public PaginatedRes<NotificationRes> list(NotificationFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return PaginatedResHandler.getPaginatedData(notificationMapper.getNotifications(
                userId(),
                req.isUnreadOnly(),
                req.getSeverity() == null ? "" : req.getSeverity().toUpperCase(Locale.ROOT),
                req.getSearchValue() == null ? "" : req.getSearchValue(),
                req.getPagination()));
    }

    /**
     * The badge count and the items behind it, in one call.
     *
     * <p>Together rather than as two endpoints: they are rendered by the same control at the same
     * moment, and served separately they can disagree — a badge reading three above a list of four
     * is the kind of small wrongness that makes people stop trusting the control entirely.</p>
     */
    public NotificationSummaryRes summary() {
        Long userId = userId();
        return NotificationSummaryRes.builder()
                .unread(notificationRepository.countUnread(userId))
                .latest(notificationMapper.getLatest(userId, BELL_SIZE))
                .build();
    }

    /**
     * Marks the given notifications read.
     *
     * <p>The ids arrive from the client and are filtered by owner in the SQL rather than checked
     * here. Same answer, one round trip, and no way for a partial match to leave half the request
     * applied — a set of ids containing one that is not yours updates the rest and ignores it.</p>
     */
    @Transactional
    public int markRead(List<Long> ids) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        return notificationRepository.markRead(userId(), ids);
    }

    @Transactional
    public int markAllRead() {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return notificationRepository.markAllRead(userId());
    }

    /**
     * Dismisses one notification — the inherited soft delete, scoped to its owner.
     *
     * <p>Silent when it matches nothing. A dismissal that has already happened is not an error, and
     * a client retrying one after a dropped response should not be shown a failure for succeeding
     * twice.</p>
     */
    @Transactional
    public void dismiss(Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        notificationRepository.dismiss(userId(), id);
    }

    /** The only way anything above learns whose notifications it is dealing with. */
    private Long userId() {
        return authenticatedUser.getId();
    }
}
