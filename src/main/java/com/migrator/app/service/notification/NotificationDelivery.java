package com.migrator.app.service.notification;

import com.migrator.app.core.enums.NotificationChannel;
import com.migrator.app.core.messaging.NotificationEvent;
import com.migrator.app.dto.res.notification.NotificationRes;
import com.migrator.app.entity.notification.Notification;
import com.migrator.app.repo.notification.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/**
 * Turns a published {@link NotificationEvent} into a stored notification and a live push
 * (Project_Requirement.md §21).
 *
 * <h3>Nothing here may break what published it</h3>
 * <p>These events come from the migration executor, in the middle of a run. A notification is a
 * courtesy on top of work that has already happened — the run's own rows are the record — so every
 * failure below is caught and logged rather than thrown. A migration that completed successfully and
 * then reported itself as failed because the bell's insert hit a constraint would be strictly worse
 * than one that completed and said nothing.</p>
 *
 * <p>Synchronous, on the publishing thread. Two writes to one indexed table cost less than handing
 * the work to another executor would, and doing it inline means the notification is durable before
 * the engine moves on — an async hand-off could lose the last one on shutdown, which is exactly the
 * "the migration failed" frame that has to survive.</p>
 *
 * <h3>The push, and why the row comes first</h3>
 * <p>The row is written, then broadcast. In that order: a client told about a notification it cannot
 * then fetch is a bug the user sees, whereas a row that exists before anybody is told is simply one
 * that shows up on the next poll. The broadcast is best-effort for the same reason as progress
 * frames — a broker that is not listening must not turn into an error anywhere upstream.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationDelivery {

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

        Notification saved = notificationRepository.save(Notification.builder()
                .userId(event.getUserId())
                .templateName(event.getTemplateName())
                // Severity is read off the template rather than the event, so it cannot vary by
                // call site - see NotificationTemplateName.
                .severity(event.getTemplateName().severity())
                .title(event.getTitle())
                .body(event.getCustomInAppBody())
                .projectId(event.getProjectId())
                .runId(event.getRunId())
                .build());

        push(saved);
    }

    private void push(Notification notification) {
        try {
            messagingTemplate.convertAndSend(USER_TOPIC + notification.getUserId(),
                    NotificationRes.builder()
                            .id(notification.getId())
                            .templateName(notification.getTemplateName().name())
                            .severity(notification.getSeverity().name())
                            .title(notification.getTitle())
                            .body(notification.getBody())
                            .projectId(notification.getProjectId())
                            .runId(notification.getRunId())
                            .createdDate(notification.getCreatedDate())
                            .readAt(notification.getReadAt())
                            .build());
        } catch (RuntimeException e) {
            // The row is already durable. A broker that is not listening costs this user a live
            // update, not the notification.
            log.debug("Could not push notification {}: {}", notification.getId(), e.getMessage());
        }
    }
}
