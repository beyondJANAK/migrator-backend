package com.migrator.app.dto.req.account;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

/** Exchanges a valid refresh token for a fresh access/refresh pair. */
@Getter
@Setter
public class RefreshTokenReq {
    @NotBlank
    private String refreshToken;
}
