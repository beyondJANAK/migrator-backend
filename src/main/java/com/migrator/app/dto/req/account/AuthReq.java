package com.migrator.app.dto.req.account;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AuthReq {
    @NotBlank
    private String username;

    @NotBlank
    private String password;
}
