package com.migrator.app.core.config;

import com.migrator.app.core.config.security.jwt.JwtService;
import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.service.access.RunAccess;
import com.migrator.app.service.account.PermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.*;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.*;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Authorization is rechecked on subscription and delivery, including token revocation. */
@Component
@RequiredArgsConstructor
public class WebSocketAuthInterceptor implements ChannelInterceptor {
    private final JwtService jwt;
    private final RunAccess access;
    private final MigrationRunRepository runs;
    private final PermissionService permissions;
    private final Map<String,String> tokens = new ConcurrentHashMap<>();

    @Override public Message<?> preSend(Message<?> message, MessageChannel channel) {
        var headers = MessageHeaderAccessor.getAccessor(message,StompHeaderAccessor.class);
        if (headers == null || headers.getCommand()==null) return message;
        var command = headers.getCommand();
        if (command == StompCommand.CONNECT) {
            String bearer = headers.getFirstNativeHeader("Authorization");
            if (bearer == null || !bearer.startsWith("Bearer ")) throw denied();
            String token = bearer.substring(7);
            Long user=jwt.extractUserId(token);
            jwt.validateToken(token);
            headers.setUser(user::toString);
            tokens.put(headers.getSessionId(),token);
        } else if (command==StompCommand.SEND) {
            throw denied();
        } else if (command==StompCommand.SUBSCRIBE) {
            authorize(headers.getSessionId(),headers.getDestination());
        }
        return message;
    }
    public ChannelInterceptor outbound() {
        return new ChannelInterceptor() {
            @Override public Message<?> preSend(Message<?> message, MessageChannel channel) {
                String destination = SimpMessageHeaderAccessor.getDestination(message.getHeaders());
                if (destination == null) return message;
                try {
                    authorize(SimpMessageHeaderAccessor.getSessionId(message.getHeaders()),destination);
                    return message;
                }
                catch (RuntimeException denied) {
                    return null;
                }
            }
        };
    }
    private void authorize(String session,String destination) {
        String token = session == null ? null : tokens.get(session);
        if (token == null || destination == null)
            throw denied();
        Long user = jwt.extractUserId(token);
        jwt.validateToken(token);
        if (destination.equals("/topic/notifications/"+user)) return;
        if (!destination.matches("/topic/migrations/[0-9]+")) throw denied();
        if (!permissions.hasPermission(user,ModuleCode.MIGRATIONS.code(),PermissionAction.VIEW)) throw denied();
        Long id = Long.valueOf(destination.substring(destination.lastIndexOf('/')+1));
        access.assertReadable(user,runs.findById(id).orElseThrow(WebSocketAuthInterceptor::denied));
    }
    @EventListener public void disconnected(SessionDisconnectEvent event) { tokens.remove(event.getSessionId()); }
    private static IllegalArgumentException denied() {
        return new IllegalArgumentException("This WebSocket action is not authorized.");
    }
}
