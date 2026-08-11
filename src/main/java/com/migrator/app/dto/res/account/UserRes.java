package com.migrator.app.dto.res.account;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A user row for the admin list and detail screens. Carries no password field of any kind.
 *
 * <p>{@code systemRoles} is a comma-joined list built in SQL rather than an extra query per row -
 * the list screen would otherwise issue N+1 lookups.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class UserRes {
    private Long id;
    private String username;
    private String email;
    /** Serialized as "active" - Lombok's getter is isActive(), which Jackson reads as that name. */
    private boolean isActive;

    /** Comma-separated system-level role names, e.g. {@code "Administrator,Auditor"}; may be null. */
    private String systemRoles;
}
