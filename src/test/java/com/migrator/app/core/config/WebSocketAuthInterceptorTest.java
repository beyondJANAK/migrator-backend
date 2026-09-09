package com.migrator.app.core.config;

import com.migrator.app.core.config.security.jwt.JwtService;
import com.migrator.app.repo.migration.MigrationRunRepository;
import com.migrator.app.service.access.RunAccess;
import com.migrator.app.service.account.PermissionService;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.*;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.MessageBuilder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WebSocketAuthInterceptorTest {
    private Message<byte[]> frame(StompCommand command,String destination) {
        var headers=StompHeaderAccessor.create(command);headers.setSessionId("session");
        headers.setNativeHeader("Authorization","Bearer token");
        if(destination!=null) headers.setDestination(destination);
        headers.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0],headers.getMessageHeaders());
    }
    @Test void forbidsCrossUserTopicsClientPublishingAndRevokedDelivery() {
        var jwt=mock(JwtService.class);when(jwt.extractUserId("token")).thenReturn(2L);
        var interceptor=new WebSocketAuthInterceptor(jwt,mock(RunAccess.class),mock(MigrationRunRepository.class),mock(PermissionService.class));
        interceptor.preSend(frame(StompCommand.CONNECT,null),null);
        assertNotNull(interceptor.preSend(frame(StompCommand.SUBSCRIBE,"/topic/notifications/2"),null));
        assertThrows(RuntimeException.class,()->interceptor.preSend(frame(StompCommand.SUBSCRIBE,"/topic/notifications/3"),null));
        assertThrows(RuntimeException.class,()->interceptor.preSend(frame(StompCommand.SUBSCRIBE,"/topic/migrations/9"),null));
        assertThrows(RuntimeException.class,()->interceptor.preSend(frame(StompCommand.SEND,"/topic/migrations/9"),null));
        when(jwt.extractUserId("token")).thenThrow(new IllegalArgumentException("expired"));
        assertNull(interceptor.outbound().preSend(frame(StompCommand.MESSAGE,"/topic/notifications/2"),null));
    }
}
