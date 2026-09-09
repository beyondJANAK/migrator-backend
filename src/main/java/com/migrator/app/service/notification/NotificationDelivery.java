package com.migrator.app.service.notification;

import com.migrator.app.core.enums.NotificationChannel;
import com.migrator.app.core.messaging.NotificationEvent;
import com.migrator.app.core.utils.common.NullAwareBeanUtils;
import com.migrator.app.dto.res.notification.NotificationRes;
import com.migrator.app.entity.notification.Notification;
import com.migrator.app.repo.notification.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationDelivery {

    private final NullAwareBeanUtils nullAwareBeanUtils;

    /** One topic per user. Subscription authorization is the socket's, not this class's. */
    private static final String USER_TOPIC = "/topic/notifications/";

    private final NotificationRepository notificationRepository;
    private final SimpMessagingTemplate messagingTemplate;

    @EventListener
    public void on(NotificationEvent event) {
        try {
            deliver(event);
        } catch (RuntimeException e) {
            log.error("Could not deliver a {} notification to user {}: {}",
                    event.getTemplateName(), event.getUserId(), e.getMessage(), e);
        }
    }

    private void deliver(NotificationEvent event) {
        if (event.getUserId() == null || event.getTemplateName() == null) {
            log.warn("Dropping a notification with no recipient or no template: {}",
                    event.getTemplateName());
            return;
        }

        // EMAIL is accepted by the event but not delivered - there is no mail sender configured in
        // this application. Logged rather than ignored: a channel that silently does nothing is how
        // somebody spends an afternoon wondering why the emails never arrived.
        if (event.getChannels() != null && event.getChannels().contains(NotificationChannel.EMAIL)) {
            log.info("Notification {} for user {} asked for EMAIL; no mail sender is configured, "
                    + "so only the in-app copy was delivered.",
                    event.getTemplateName(), event.getUserId());
        }
        if (event.getChannels() != null
                && !event.getChannels().contains(NotificationChannel.IN_APP)) {
            return;
        }

        Notification mappedNotification = nullAwareBeanUtils.copyForInsert(event, Notification::new, "severity", "body", "readAt");
        mappedNotification.setSeverity(event.getTemplateName().severity());
        mappedNotification.setBody(event.getCustomInAppBody());
        Notification saved = notificationRepository.save(mappedNotification);

        push(saved);
    }

    private void push(Notification notification) {
        try {
            NotificationRes response = nullAwareBeanUtils.copy(notification, NotificationRes::new);
            response.setTemplateName(notification.getTemplateName().name());
            response.setSeverity(notification.getSeverity().name());
            messagingTemplate.convertAndSend(USER_TOPIC + notification.getUserId(), response);
        } catch (RuntimeException e) {
            // The row is already durable. A broker that is not listening costs this user a live
            // update, not the notification.
            log.debug("Could not push notification {}: {}", notification.getId(), e.getMessage());
        }
    }
}
