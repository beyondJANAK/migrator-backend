package com.migrator.app.service.account;

import com.migrator.app.core.config.security.jwt.JwtService;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.exception.UnauthorizedException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.dto.req.account.AuthReq;
import com.migrator.app.dto.req.account.RefreshTokenReq;
import com.migrator.app.dto.res.account.AuthRes;
import com.migrator.app.entity.account.User;
import com.migrator.app.enums.audit.AuditAction;
import com.migrator.app.repo.account.UserRepository;
import com.migrator.app.service.audit.AuditWriter;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditWriter auditWriter;
    private final String className = this.getClass().getName();

    public AuthRes login(AuthReq req, HttpServletRequest request) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);

        User user = userRepository.findByUsername(req.getUsername()).orElseThrow(() -> {
            auditWriter.signIn(AuditAction.LOGIN_FAILED, null, req.getUsername(), request);
            return new UnauthorizedException(Message.INVALID_CREDENTIALS);
        });

        if (!passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            auditWriter.signIn(AuditAction.LOGIN_FAILED, user.getId(), req.getUsername(), request);
            throw new UnauthorizedException(Message.INVALID_CREDENTIALS);
        }

        // No role/permission claims in the token on purpose: roles are dynamic and per-project, so
        // baking them in would let a revoked permission stay valid until the token expired.
        // Authorization resolves per request through PermissionService (Redis-cached).
        Map<String, Object> claims = new HashMap<>();
        claims.put("email", user.getEmail());
        claims.put("sv", user.getSessionVersion());
        claims.put("sid", UUID.randomUUID().toString());

        String accessToken = jwtService.generateToken(user.getId(), user.getUsername(), claims);
        String refreshToken = jwtService.generateRefreshToken(user.getId(), user.getUsername(), claims);

        auditWriter.signIn(AuditAction.LOGIN, user.getId(), user.getUsername(), request);

        return new AuthRes(accessToken, refreshToken, user.getId(), user.getUsername());
    }

    /**
     * Invalidates the caller's access token by blacklisting it in Redis for its remaining life.
     * Without this a "logged out" token stays valid until it expires on its own.
     */
    public Boolean logout(String accessToken, HttpServletRequest request) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        if (accessToken != null && !accessToken.isBlank()) {
            // Read before the token is blacklisted: afterwards it no longer identifies anybody, and
            // the sign-out would be recorded against SYSTEM.
            Long userId = signedInUserId(accessToken);
            jwtService.revokeSession(accessToken);
            auditWriter.signIn(AuditAction.LOGOUT, userId, null, request);
        }
        return true;
    }

    /** The id inside a token, or null if it will not parse - a sign-out is not worth failing over. */
    private Long signedInUserId(String accessToken) {
        try {
            return jwtService.extractUserId(accessToken);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Issues a fresh token pair from a valid refresh token. The old refresh token is blacklisted
     * so it cannot be replayed - a refresh token is single-use by design.
     */
    public AuthRes refreshToken(RefreshTokenReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);

        if (jwtService.isTokenBlacklisted(req.getRefreshToken())) {
            throw new UnauthorizedException("This session has already ended. Please log in again.");
        }

        Claims refreshClaims = jwtService.consumeRefreshToken(req.getRefreshToken());
        Long userId = refreshClaims.get("userId", Number.class).longValue();
        User user = EntityLookupUtil.findByIdOrThrow(userRepository, userId, "User");
        Map<String, Object> claims = new HashMap<>();
        claims.put("email", user.getEmail());
        claims.put("sv", refreshClaims.get("sv", Number.class).longValue());
        claims.put("sid", refreshClaims.get("sid", String.class));

        return new AuthRes(
                jwtService.generateToken(user.getId(), user.getUsername(), claims),
                jwtService.generateRefreshToken(user.getId(), user.getUsername(), claims),
                user.getId(),
                user.getUsername());
    }
}
