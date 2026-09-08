package com.migrator.app.core.config;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * The STOMP/WebSocket transport (the project plan's callout #7).
 *
 * <p>Two features publish on it: live migration progress on {@code /topic/migrations/{runId}}, and
 * notifications on {@code /topic/notifications/{userId}}. Neither destination is registered here -
 * the simple broker accepts anything under {@code /topic} - so the access rules live in
 * {@link WebSocketAuthInterceptor}, which is the only thing standing between a per-user topic and
 * anybody who can guess a number.</p>
 */
@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final WebSocketAuthInterceptor authInterceptor;
    @Value("${app.cors.allowed-origins}")
    private String[] allowedOrigins;

    /**
     * Authentication and per-topic authorization for the socket (slice 14).
     *
     * <p>Here rather than in the REST filter chain because {@code /ws/**} has to be whitelisted
     * there - a SockJS handshake cannot carry an {@code Authorization} header. The STOMP CONNECT
     * frame can, so that is where the token is checked.</p>
     */
    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(authInterceptor);
    }

    @Override
    public void configureClientOutboundChannel(ChannelRegistration registration) {
        registration.interceptors(authInterceptor.outbound());
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns(allowedOrigins)
                .withSockJS();
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
        registry.setApplicationDestinationPrefixes("/app");
    }
}
