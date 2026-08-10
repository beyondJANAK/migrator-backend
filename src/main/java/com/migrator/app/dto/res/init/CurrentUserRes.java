package com.migrator.app.dto.res.init;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/** Identity block of the init payload - who the frontend should show as logged in. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CurrentUserRes {
    private Long id;
    private String username;
    private String email;

    /** Names of the user's system-level roles, for display only - never for gating. */
    private List<String> systemRoles;
}
