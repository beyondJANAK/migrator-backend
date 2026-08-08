package com.migrator.app.common.config.auditing;

import lombok.Getter;
import lombok.Setter;
import org.springframework.context.annotation.Scope;
import org.springframework.context.annotation.ScopedProxyMode;
import org.springframework.stereotype.Component;

import java.util.List;

@Getter
@Setter
@Component
@Scope(scopeName = "request", proxyMode = ScopedProxyMode.TARGET_CLASS)
public class AuthenticatedUser {
    private Long id;
    private String userType;
    private String accessToken;
    private String username;
    private String email;
    private String role;
    private List<String> scopes;
    private Long userTypeId;
    private String deviceId;
    private String clientType;

    public String getUsername() {
        return username != null ? username : "System";
    }
}
