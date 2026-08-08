package com.migrator.app.common.config.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.migrator.app.common.dto.res.GlobalApiRes;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AccountExpiredException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Slf4j
@Component
public class AuthEntryPoint implements AuthenticationEntryPoint {
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException, ServletException {

        response.setContentType("application/json");
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);

        log.error(authException.getMessage(), authException);

        String errorMessage = switch (authException) {
            case BadCredentialsException badCredentialsException -> "Invalid username or password.";
            case DisabledException disabledException -> "Your account has been disabled. Please contact support.";
            case LockedException lockedException -> "Your account has been locked due to too many failed attempts.";
            case AccountExpiredException accountExpiredException -> "Your account has expired. Please contact support.";
            case CredentialsExpiredException credentialsExpiredException -> "Your credentials have expired. Please update your password.";
            default -> "Authentication failed.";
        };

        GlobalApiRes<Object> globalApiResponse = GlobalApiRes.builder()
                .success(false)
                .message(errorMessage)
                .build();

        String jsonResponse = new ObjectMapper().writeValueAsString(globalApiResponse);
        response.getWriter().write(jsonResponse);
    }
}
