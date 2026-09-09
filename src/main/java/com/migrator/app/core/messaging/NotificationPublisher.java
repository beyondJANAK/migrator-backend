package com.migrator.app.core.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NotificationPublisher {

    private final ApplicationEventPublisher applicationEventPublisher;

    public void publish(NotificationEvent event) {
        applicationEventPublisher.publishEvent(event);
    }
}
