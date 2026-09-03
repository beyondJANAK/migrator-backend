package com.migrator.app.core.config;

import com.migrator.app.core.config.security.jwt.JwtService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.List;

/**
 * Who is on the other end of a WebSocket, and what they are allowed to listen to.
 *
 * <h3>Why the REST filter chain does not cover this</h3>
 * <p>{@code /ws/**} is whitelisted in {@code GlobalAppConstants.WHITELISTED_URLS}, and it has to be:
 * a SockJS handshake cannot carry an {@code Authorization} header, so a filter that demanded one
 * would make the socket unopenable. Authentication therefore happens one layer up, on the STOMP
 * {@code CONNECT} frame, which <em>can</em> carry headers — the frontend's client already sends the
 * token there.</p>
 *
 * <p>Without this, {@code /topic/notifications/{userId}} would be readable by anybody who could
 * reach the port and guess a number, and that is a topic carrying one person's private list. The
 * same was already true of the progress topics; requiring a valid token to connect closes both to
 * strangers.</p>
 *
 * <h3>What it checks, and what it does not</h3>
 * <p><b>CONNECT</b> must carry a valid, non-blacklisted access token; the resolved user id becomes
 * the session's {@link Principal}. <b>SUBSCRIBE</b> to a per-user topic must name that same id.</p>
 *
 * <p>It does <b>not</b> yet authorize {@code /topic/migrations/{runId}} per run — that needs the
 * project-access check, and the helper that performs it reads the request-scoped authenticated user,
 * which does not exist on a STOMP thread. Every subscriber is at least a known, signed-in user, and
 * a progress frame carries counters rather than data. Narrowing it to project members is worth doing
 * and is deliberately not smuggled into this slice.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebSocketAuthInterceptor implements ChannelInterceptor {

    /** Topics whose last path segment is the user id they belong to. */
    private static final String USER_TOPIC_PREFIX = "/topic/notifications/";

    private final JwtService jwtService;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor =
                MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            accessor.setUser(authenticate(accessor));
        } else if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            authorize(accessor);
        }
        return message;
    }

    private Principal authenticate(StompHeaderAccessor accessor) {
        String token = bearerToken(accessor);
        if (token == null) {
            throw new IllegalArgumentException("A WebSocket connection needs an access token.");
        }
        // Same three questions the REST filter asks, in the same order: is it a well-formed access
        // token, is it still valid, and has it been signed out. A token revoked at logout must not
        // keep a socket alive for as long as the browser stays open.
        if (!jwtService.isAccessToken(token) || !jwtService.isTokenValid(token)
                || jwtService.isTokenBlacklisted(token)) {
            throw new IllegalArgumentException("That access token is not usable.");
        }
        Long userId = jwtService.extractUserId(token);
        return () -> String.valueOf(userId);
    }

    private void authorize(StompHeaderAccessor accessor) {
        String destination = accessor.getDestination();
        if (destination == null || !destination.startsWith(USER_TOPIC_PREFIX)) {
            return;
        }
        Principal user = accessor.getUser();
        String owner = destination.substring(USER_TOPIC_PREFIX.length());
        if (user == null || !owner.equals(user.getName())) {
            log.warn("Refused a subscription to {} by {}", destination,
                    user == null ? "an unauthenticated session" : user.getName());
            throw new IllegalArgumentException("That is not your notification channel.");
        }
    }

    private String bearerToken(StompHeaderAccessor accessor) {
        List<String> header = accessor.getNativeHeader("Authorization");
        if (header == null || header.isEmpty()) {
            return null;
        }
        String value = header.getFirst();
        return value != null && value.startsWith("Bearer ") ? value.substring(7) : null;
    }
}
