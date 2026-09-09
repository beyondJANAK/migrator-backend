package com.migrator.app.service.notification;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.res.PaginatedRes;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.handler.PaginatedResHandler;
import com.migrator.app.dto.req.notification.NotificationFilterReq;
import com.migrator.app.dto.res.notification.NotificationRes;
import com.migrator.app.mapper.notification.NotificationMapper;
import com.migrator.app.repo.notification.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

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
                authenticatedUser.getId(),
                req.isUnreadOnly(),
                req.getSeverity() == null ? "" : req.getSeverity().toUpperCase(Locale.ROOT),
                req.getSearchValue() == null ? "" : req.getSearchValue(),
                req.getPagination()));
    }

    public long unreadCount() {
        return notificationRepository.countUnread(authenticatedUser.getId());
    }

    public List<NotificationRes> latest() {
        return notificationMapper.getLatest(authenticatedUser.getId(), BELL_SIZE);
    }

    @Transactional
    public int markRead(List<Long> ids) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        return notificationRepository.markRead(authenticatedUser.getId(), ids);
    }

    @Transactional
    public int markAllRead() {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return notificationRepository.markAllRead(authenticatedUser.getId());
    }

    @Transactional
    public void dismiss(Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        notificationRepository.dismiss(authenticatedUser.getId(), id);
    }

}
