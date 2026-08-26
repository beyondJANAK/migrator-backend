package com.migrator.app.dto.res.account;

import java.time.LocalDateTime;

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

    /** How many roles the user holds - the chip row truncates, this does not. */
    private int roleCount;

    /** Projects the user is a member of. Zero means they can sign in but reach no project. */
    private int projectCount;

    /** When the account was created, and when it was last changed. Both list-only. */
    private LocalDateTime createdDate;

    private LocalDateTime modifiedDate;
}
