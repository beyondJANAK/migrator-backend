package com.migrator.app.dto.req.account;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Save-or-update a user (id null = create) - Project_Requirement.md §1. */
@Getter
@Setter
public class UserReq {

    private Long id;

    @NotBlank
    @Size(min = 3, max = 100)
    @Pattern(regexp = "^[a-zA-Z0-9._-]+$", message = "must contain only letters, digits, dots, underscores or hyphens")
    private String username;

    @NotBlank
    @Email
    @Size(max = 150)
    private String email;

    @Size(min = 8, max = 100)
    private String password;
}
