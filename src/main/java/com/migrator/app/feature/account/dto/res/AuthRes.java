package com.migrator.app.feature.account.dto.res;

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
public class AuthRes {
    private String accessToken;
    private String refreshToken;
    private Long userId;
    private String username;
    private String role;
}
