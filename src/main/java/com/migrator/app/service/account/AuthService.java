package com.migrator.app.service.account;

import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.config.security.jwt.JwtService;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.exception.UnauthorizedException;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.dto.req.account.AuthReq;
import com.migrator.app.dto.req.account.RefreshTokenReq;
import com.migrator.app.dto.res.account.AuthRes;
import com.migrator.app.entity.account.User;
import com.migrator.app.repo.account.UserRepository;
import lombok.RequiredArgsConstructor;
import io.jsonwebtoken.Claims;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

/**
 * Slice 0 scope: login only. Full user CRUD / activate-deactivate / reset-password is a
 * later slice (Project_Requirement.md §1).
 *
 * <p>Deviation from the reference AuthService: this uses PasswordEncoder.matches directly
 * instead of routing through Spring's AuthenticationManager + a UserDetailsService. The
 * reference wiring (UserDetailInfoService, custom UserDetails) exists to plug into
 * @PreAuthorize-style authorities later; since this project's authorization model is the same
 * explicit service-level checks the pattern doc documents (§22.1), the extra indirection isn't
 * needed yet and can be introduced when role-based method security actually lands.</p>
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final String className = this.getClass().getName();

    public AuthRes login(AuthReq req, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);

        User user = userRepository.findByUsername(req.getUsername())
                .orElseThrow(() -> new UnauthorizedException(Message.INVALID_CREDENTIALS));

        if (!passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            throw new UnauthorizedException(Message.INVALID_CREDENTIALS);
        }

        // No role/permission claims in the token on purpose: roles are dynamic and per-project, so
        // baking them in would let a revoked permission stay valid until the token expired.
        // Authorization resolves per request through PermissionService (Redis-cached).
        Map<String, Object> claims = new HashMap<>();
        claims.put("email", user.getEmail());

        String accessToken = jwtService.generateToken(user.getId(), user.getUsername(), claims);
        String refreshToken = jwtService.generateRefreshToken(user.getId(), user.getUsername());

        return AuthRes.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .userId(user.getId())
                .username(user.getUsername())
                .build();
    }

    /**
     * Invalidates the caller's access token by blacklisting it in Redis for its remaining life.
     * Without this a "logged out" token stays valid until it expires on its own.
     */
    public Boolean logout(String accessToken, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        if (accessToken != null && !accessToken.isBlank()) {
            jwtService.blacklistToken(accessToken);
        }
        return true;
    }

    /**
     * Issues a fresh token pair from a valid refresh token. The old refresh token is blacklisted
     * so it cannot be replayed - a refresh token is single-use by design.
     */
    public AuthRes refreshToken(RefreshTokenReq req, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);

        if (jwtService.isTokenBlacklisted(req.getRefreshToken())) {
            throw new UnauthorizedException("This session has already ended. Please log in again.");
        }

        Long userId;
        String username;
        try {
            Claims refreshClaims = jwtService.validateRefreshToken(req.getRefreshToken());
            // Read the jti, falling back to the userId claim so tokens issued before the jti was
            // added to refresh tokens still resolve.
            userId = refreshClaims.getId() != null
                    ? Long.parseLong(refreshClaims.getId())
                    : refreshClaims.get("userId", Number.class).longValue();
            username = refreshClaims.getSubject();
        } catch (Exception e) {
            throw new UnauthorizedException("Your session has expired. Please log in again.");
        }

        // Re-read the user so a deactivated or deleted account cannot refresh its way back in.
        User user = EntityLookupUtil.findByIdOrThrow(userRepository, userId, "User");
        if (!user.getUsername().equals(username)) {
            throw new UnauthorizedException("Your session is no longer valid. Please log in again.");
        }

        jwtService.blacklistToken(req.getRefreshToken());

        Map<String, Object> claims = new HashMap<>();
        claims.put("email", user.getEmail());

        return AuthRes.builder()
                .accessToken(jwtService.generateToken(user.getId(), user.getUsername(), claims))
                .refreshToken(jwtService.generateRefreshToken(user.getId(), user.getUsername()))
                .userId(user.getId())
                .username(user.getUsername())
                .build();
    }
}
