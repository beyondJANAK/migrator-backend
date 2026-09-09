package com.migrator.app.dto.req.account;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ResetPasswordReq {

    @NotNull
    private Long userId;

    @NotBlank
    @Size(min = 8, max = 100)
    private String newPassword;
}
