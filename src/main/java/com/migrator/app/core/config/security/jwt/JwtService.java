package com.migrator.app.core.config.security.jwt;

import com.migrator.app.core.dto.AuthenticatedDetail;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.UnauthorizedException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.Map;

@Slf4j
@Component
public class JwtService {

    private final String secretKey;
    private final String secretRefreshKey;
    private final RedisTemplate<String, String> redisTemplate;

    private SecretKey accessKey;
    private SecretKey refreshKey;

    private static final String BLACKLIST_PREFIX = "jwt:blacklist:";

    @Value("${jwt.access-expiry}") private Long expiryTime;
    @Value("${jwt.refresh-expiry}") private Long refreshExpiryTime;
    @Value("${jwt.issuer:migrator}") private String issuer;

    public JwtService(@Value("${jwt.secret-key}") String secretKey,
                      @Value("${jwt.refresh-key}") String secretRefreshKey,
                      RedisTemplate<String, String> redisTemplate) {
        this.secretKey = secretKey;
        this.secretRefreshKey = secretRefreshKey;
        this.redisTemplate = redisTemplate;
    }

    @PostConstruct
    public void init() {
        this.accessKey = Keys.hmacShaKeyFor(Base64.getDecoder().decode(secretKey));
        this.refreshKey = Keys.hmacShaKeyFor(Base64.getDecoder().decode(secretRefreshKey));
    }

    public String generateToken(Long userId, String username, Map<String, Object> claims) {
        claims.put("type", "access");
        return Jwts.builder()
                .id(String.valueOf(userId))
                .subject(username)
                .claims(claims)
                .issuer(issuer)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + expiryTime))
                .signWith(accessKey)
                .compact();
    }

    public String generateRefreshToken(Long userId, String username) {
        return Jwts.builder()
                // claims() first: it replaces the claim map, so setting id/subject before it would
                // be discarded. Id is set symmetrically with the access token so both are readable
                // the same way.
                .claims(Map.of("userId", userId, "type", "refresh"))
                .id(String.valueOf(userId))
                .subject(username)
                .issuer(issuer)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + refreshExpiryTime))
                .signWith(refreshKey)
                .compact();
    }

    public Claims validateToken(String token) {
        try {
            return Jwts.parser().verifyWith(accessKey).build()
                    .parseSignedClaims(token).getPayload();
        } catch (ExpiredJwtException e) {
            throw new BadRequestException(Message.EXPIRED, "Token");
        } catch (JwtException e) {
            throw new BadRequestException(Message.INVALID, "Token");
        }
    }

    public boolean isAccessToken(String token) {
        try {
            Claims claims = Jwts.parser().verifyWith(accessKey).build().parseSignedClaims(token).getPayload();
            return "access".equals(claims.get("type", String.class));
        } catch (JwtException e) {
            return false;
        }
    }

    public Claims validateRefreshToken(String refreshToken) {
        try {
            return Jwts.parser().verifyWith(refreshKey).build()
                    .parseSignedClaims(refreshToken).getPayload();
        } catch (ExpiredJwtException e) {
            throw new UnauthorizedException(Message.EXPIRED, "Refresh Token");
        } catch (JwtException e) {
            throw new UnauthorizedException(Message.INVALID, "Refresh Token");
        }
    }

    public boolean isTokenExpired(String token) {
        try {
            return validateToken(token).getExpiration().before(new Date());
        } catch (Exception e) { return true; }
    }

    public boolean isTokenValid(String token) {
        try {
            Claims claims = Jwts.parser().verifyWith(accessKey).build()
                    .parseSignedClaims(token).getPayload();
            return claims.getExpiration().after(new Date());
        } catch (Exception e) { return false; }
    }

    public void blacklistToken(String token) {
        try {
            Claims claims = Jwts.parser().verifyWith(accessKey).build()
                    .parseSignedClaims(token).getPayload();
            long ttl = claims.getExpiration().getTime() - System.currentTimeMillis();
            if (ttl > 0) {
                redisTemplate.opsForValue().set(BLACKLIST_PREFIX + token, "blacklisted", Duration.ofMillis(ttl));
            }
        } catch (JwtException e) {
            log.warn("Could not blacklist token: {}", e.getMessage());
        }
    }

    public boolean isTokenBlacklisted(String token) {
        Boolean hasKey = redisTemplate.hasKey(BLACKLIST_PREFIX + token);
        return Boolean.TRUE.equals(hasKey);
    }

    public Long extractUserId(String token) {
        return Long.valueOf(validateToken(token).getId());
    }

    public Authentication getAuthentication(String token, HttpServletRequest request) {
        Claims claims = validateToken(token);
        AuthenticatedDetail detail = AuthenticatedDetail.builder()
                .id(Long.valueOf(claims.getId()))
                .userType(claims.get("userType", String.class))
                .fullName(claims.get("fullName", String.class))
                .role(claims.get("role", String.class))
                .email(claims.get("email", String.class))
                .accessToken(token)
                .username(claims.getSubject())
                .build();
        UsernamePasswordAuthenticationToken authToken =
                new UsernamePasswordAuthenticationToken(detail, null, null);
        authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        return authToken;
    }
}
