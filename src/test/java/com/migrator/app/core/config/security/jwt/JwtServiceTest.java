package com.migrator.app.core.config.security.jwt;

import com.migrator.app.entity.account.User;
import com.migrator.app.repo.account.UserRepository;
import org.junit.jupiter.api.*;
import org.springframework.data.redis.core.*;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtServiceTest {
    private JwtService jwt;
    private User user;
    private Set<String> revoked;
    @BeforeEach @SuppressWarnings("unchecked") void setup() {
        RedisTemplate<String,String> redis=mock(RedisTemplate.class);
        ValueOperations<String,String> values=mock(ValueOperations.class);
        var users=mock(UserRepository.class);
        revoked=new HashSet<>();
        when(redis.opsForValue()).thenReturn(values);
        when(redis.hasKey(anyString())).thenAnswer(call->revoked.contains(call.getArgument(0)));
        when(values.setIfAbsent(anyString(),anyString(),any(Duration.class))).thenAnswer(call->revoked.add(call.getArgument(0)));
        doAnswer(call->{revoked.add(call.getArgument(0));return null;}).when(values).set(anyString(),anyString(),any(Duration.class));
        user=User.builder().id(1L).username("alice").build(); user.setActive(true);
        when(users.findById(1L)).thenReturn(Optional.of(user));
        jwt=new JwtService(Base64.getEncoder().encodeToString(new byte[32]),Base64.getEncoder().encodeToString(new byte[48]),redis,users);
        ReflectionTestUtils.setField(jwt,"expiryTime",60_000L);
        ReflectionTestUtils.setField(jwt,"refreshExpiryTime",120_000L);
        ReflectionTestUtils.setField(jwt,"issuer","migrator");jwt.init();
    }
    private Map<String,Object> claims(){return Map.of("sid","session-1","sv",0L);}
    @Test void refreshTokenCanBeConsumedOnlyOnceAndTokensAreUnique() {
        String refresh=jwt.generateRefreshToken(1L,"alice",claims());
        assertNotEquals(refresh,jwt.generateRefreshToken(1L,"alice",claims()));
        assertNotNull(jwt.consumeRefreshToken(refresh));
        assertThrows(RuntimeException.class,()->jwt.consumeRefreshToken(refresh));
    }
    @Test void logoutRevokesAccessAndRefreshIncludingRotatedTokens() {
        String access=jwt.generateToken(1L,"alice",claims());
        String refresh=jwt.generateRefreshToken(1L,"alice",claims());
        jwt.revokeSession(access);
        assertFalse(jwt.isTokenValid(access));
        assertThrows(RuntimeException.class,()->jwt.validateRefreshToken(refresh));
    }
    @Test void passwordResetAndDeactivationRejectExistingSessions() {
        String access=jwt.generateToken(1L,"alice",claims());
        assertNotNull(jwt.validateToken(access));
        user.setSessionVersion(1);assertFalse(jwt.isTokenValid(access));
        user.setSessionVersion(0);user.setActive(false);assertFalse(jwt.isTokenValid(access));
    }
    @Test void tokenTypeAndSigningKeyAreNotInterchangeable() {
        String access=jwt.generateToken(1L,"alice",claims());
        String refresh=jwt.generateRefreshToken(1L,"alice",claims());
        assertThrows(RuntimeException.class,()->jwt.validateToken(refresh));
        assertThrows(RuntimeException.class,()->jwt.validateRefreshToken(access));
        jwt.blacklistToken(refresh);
        assertThrows(RuntimeException.class,()->jwt.validateRefreshToken(refresh));
    }
}
