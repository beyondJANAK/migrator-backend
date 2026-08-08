package com.migrator.app.common.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Monolith substitution for the reference project's RabbitMQ NotificationPublisher
 * (BACKEND_PROJECT_PATTERN.md §27): same event DTO, but published in-process via Spring's
 * ApplicationEventPublisher instead of a broker. A future notification feature listens with
 * @EventListener(NotificationEvent.class); swapping back to a real broker later only means
 * replacing this class's body.
 */
@Component
@RequiredArgsConstructor
public class NotificationPublisher {

    private final ApplicationEventPublisher applicationEventPublisher;

    public void publish(NotificationEvent event) {
        applicationEventPublisher.publishEvent(event);
    }
}
