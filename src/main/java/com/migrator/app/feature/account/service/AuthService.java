package com.migrator.app.feature.account.service;

import com.migrator.app.common.constants.GlobalAppConstants;
import com.migrator.app.common.config.security.jwt.JwtService;
import com.migrator.app.common.enums.Message;
import com.migrator.app.common.exception.UnauthorizedException;
import com.migrator.app.common.utils.common.AppUtil;
import com.migrator.app.common.utils.common.LOG;
import com.migrator.app.feature.account.dto.req.AuthReq;
import com.migrator.app.feature.account.dto.res.AuthRes;
import com.migrator.app.feature.account.entity.User;
import com.migrator.app.feature.account.repo.UserRepository;
import lombok.RequiredArgsConstructor;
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

        Map<String, Object> claims = new HashMap<>();
        claims.put("role", user.getRole().name());
        claims.put("userType", user.getRole().name());
        claims.put("email", user.getEmail());

        String accessToken = jwtService.generateToken(user.getId(), user.getUsername(), claims);
        String refreshToken = jwtService.generateRefreshToken(user.getId(), user.getUsername());

        return AuthRes.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .userId(user.getId())
                .username(user.getUsername())
                .role(user.getRole().name())
                .build();
    }
}
