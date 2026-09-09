package com.migrator.app.core.config.security.jwt;

import com.migrator.app.core.dto.AuthenticatedDetail;
import com.migrator.app.core.exception.UnauthorizedException;
import com.migrator.app.repo.account.UserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Signed tokens with atomic refresh consumption and revocable sessions. Old tokens require login. */
@Component
public class JwtService {
    private final String secretKey;
    private final String secretRefreshKey;
    private final RedisTemplate<String, String> redis;
    private final UserRepository users;
    private SecretKey accessKey;
    private SecretKey refreshKey;
    private static final String BLACKLIST = "jwt:blacklist:";
    private static final String REVOKED = "jwt:session:";
    @Value("${jwt.access-expiry}")
    private Long expiryTime;
    @Value("${jwt.refresh-expiry}")
    private Long refreshExpiryTime;
    @Value("${jwt.issuer:migrator}")
    private String issuer;

    public JwtService(
            @Value("${jwt.secret-key}") String secretKey,
            @Value("${jwt.refresh-key}") String secretRefreshKey,
            RedisTemplate<String, String> redis,
            UserRepository users
    ) {
        this.secretKey = secretKey;
        this.secretRefreshKey = secretRefreshKey;
        this.redis = redis;
        this.users = users;
    }

    @PostConstruct
    public void init() {
        accessKey = Keys.hmacShaKeyFor(Base64.getDecoder().decode(secretKey));
        refreshKey = Keys.hmacShaKeyFor(Base64.getDecoder().decode(secretRefreshKey));
        if (Arrays.equals(accessKey.getEncoded(), refreshKey.getEncoded())) {
            throw new IllegalStateException("Access and refresh signing keys must be different.");
        }
    }

    public String generateToken(Long userId, String username, Map<String, Object> claims) {
        return issue(userId, username, claims, "access", accessKey, expiryTime);
    }

    public String generateRefreshToken(Long userId, String username, Map<String, Object> claims) {
        return issue(userId, username, claims, "refresh", refreshKey, refreshExpiryTime);
    }

    private String issue(Long userId, String username, Map<String, Object> input, String type,
                         SecretKey key, long life) {
        Map<String, Object> claims = new HashMap<>(input);
        claims.put("userId", userId);
        claims.put("type", type);
        if (!claims.containsKey("sid") || !claims.containsKey("sv")) {
            throw new IllegalArgumentException("A token needs a session id and account version.");
        }
        return Jwts.builder()
                .claims(claims)
                .id(UUID.randomUUID().toString())
                .subject(username)
                .issuer(issuer)
                .issuedAt(new Date()).expiration(new Date(System.currentTimeMillis() + life))
                .signWith(key)
                .compact();
    }

    public Claims validateToken(String token) { return validate(token, accessKey, "access"); }
    public Claims validateRefreshToken(String token) { return validate(token, refreshKey, "refresh"); }

    private Claims validate(String token, SecretKey key, String type) {
        try {
            Claims claims = Jwts.parser().verifyWith(key).requireIssuer(issuer).require("type", type)
                    .build().parseSignedClaims(token).getPayload();
            Number id = claims.get("userId", Number.class);
            Number version = claims.get("sv", Number.class);
            String session = claims.get("sid", String.class);
            if (id == null || version == null || session == null || claims.getId() == null || redis.hasKey(REVOKED + session) || isTokenBlacklisted(token))
                throw new UnauthorizedException("This session has ended. Please log in again.");
            var user = users.findById(id.longValue()).orElseThrow(() -> new UnauthorizedException("This account is not active."));
            if (!user.isActive() || user.getSessionVersion() != version.longValue() || !user.getUsername().equals(claims.getSubject()))
                throw new UnauthorizedException("This session has ended. Please log in again.");
            return claims;
        } catch (UnauthorizedException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new UnauthorizedException("Your session cannot be verified. Please log in again.");
        }
    }

    /** SET NX consumes a valid refresh token exactly once, including simultaneous requests. */
    public Claims consumeRefreshToken(String token) {
        Claims claims = validateRefreshToken(token);
        Duration ttl = Duration.ofMillis(Math.max(1, claims.getExpiration().getTime() - System.currentTimeMillis()));
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(BLACKLIST + token, "used", ttl))) {
            throw new UnauthorizedException("This refresh token was already used.");
        }
        return claims;
    }

    /** Revokes the complete session, including refresh tokens issued just before logout. */
    public void revokeSession(String token) {
        Claims claims = validateToken(token);
        redis.opsForValue().set(REVOKED + claims.get("sid", String.class), "revoked", Duration.ofMillis(Math.max(expiryTime, refreshExpiryTime)));
    }

    public void blacklistToken(String token) {
        Claims claims;
        try { claims = validateToken(token); }
        catch (UnauthorizedException e) { claims = validateRefreshToken(token); }
        redis.opsForValue().set(BLACKLIST + token, "revoked", Duration.ofMillis(Math.max(1, claims.getExpiration().getTime() - System.currentTimeMillis())));
    }

    public boolean isTokenBlacklisted(String token) { return redis.hasKey(BLACKLIST + token); }
    public boolean isAccessToken(String token) { return isTokenValid(token); }
    public boolean isTokenExpired(String token) { return !isTokenValid(token); }
    public boolean isTokenValid(String token) {
        try { validateToken(token); return true; } catch (RuntimeException e) { return false; }
    }
    public Long extractUserId(String token) {
        return validateToken(token).get("userId", Number.class).longValue();
    }

    public Authentication getAuthentication(String token, HttpServletRequest request) {
        Claims claims = validateToken(token);
        var detail = AuthenticatedDetail.builder().id(claims.get("userId", Number.class).longValue())
                .email(claims.get("email", String.class)).accessToken(token).username(claims.getSubject()).build();
        var authentication = new UsernamePasswordAuthenticationToken(detail, null, null);
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        return authentication;
    }
}
