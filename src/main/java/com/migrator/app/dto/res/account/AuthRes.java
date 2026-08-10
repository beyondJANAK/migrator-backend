package com.migrator.app.dto.res.account;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
/**
 * Login response. Deliberately carries no role/permission data - the client calls
 * {@code GET /init} straight after login for that, so there is exactly one place permissions are
 * produced and no chance of the two disagreeing.
 */
public class AuthRes {
    private String accessToken;
    private String refreshToken;
    private Long userId;
    private String username;
}
