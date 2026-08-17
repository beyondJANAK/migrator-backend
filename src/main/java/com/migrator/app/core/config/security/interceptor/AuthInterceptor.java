package com.migrator.app.core.config.security.interceptor;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.AuthenticatedDetail;
import com.migrator.app.core.exception.BadRequestException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.NonNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Per-request identity gate. Requires a URN header (traceability) and a deviceId header
 * with a real MBL_/WEB_/UNKNOWN_ prefix - this is the R1 fix from BACKEND_PROJECT_PATTERN.md
 * §30: the original reference had this check as a boolean tautology
 * ({@code !(a.startsWith("MBL_") || !a.startsWith("WEB_") || !a.equals("UNKNOWN_"))}) that could
 * never be true, so any deviceId passed. Here it's a real prefix check.
 */
@Configuration
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private final AuthenticatedUser authenticatedUser;

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request,
                             @NonNull HttpServletResponse response,
                             @NonNull Object handler) {
        // Only the requirement is checked here; the value itself is already in the MDC, put there
        // by RequestUrnFilter, which also covers the whitelisted endpoints this interceptor skips.
        String urn = request.getHeader(GlobalAppConstants.HEADER_NAME_URN);
        if (urn == null || urn.isEmpty()) {
            throw new BadRequestException("Missing URN header.");
        }
        String deviceId = request.getHeader(GlobalAppConstants.HEADER_NAME_DEVICE_ID);
        if (deviceId == null || !(deviceId.startsWith("MBL_") || deviceId.startsWith("WEB_") || deviceId.startsWith("UNKNOWN_"))) {
            throw new BadRequestException("Invalid deviceId: must start with MBL_, WEB_ or UNKNOWN_");
        }

        authenticatedUser.setDeviceId(deviceId);
        authenticatedUser.setClientType(deviceId.split("_")[0]);

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated() && authentication.getPrincipal() instanceof AuthenticatedDetail detail) {
            authenticatedUser.setId(detail.getId());
            authenticatedUser.setUsername(detail.getUsername());
            authenticatedUser.setEmail(detail.getEmail());
            authenticatedUser.setRole(detail.getRole());
            authenticatedUser.setScopes(detail.getScopes());
            authenticatedUser.setUserType(detail.getUserType());
            authenticatedUser.setUserTypeId(detail.getUserTypeId());
            authenticatedUser.setAccessToken(detail.getAccessToken());
        }
        return true;
    }
}
