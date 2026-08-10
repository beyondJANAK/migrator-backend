package com.migrator.app.core.security.permission;

import com.migrator.app.core.dto.AuthenticatedDetail;
import com.migrator.app.enums.rbac.PermissionAction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.PermissionEvaluator;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.io.Serializable;

/**
 * Backs {@code hasPermission(...)} inside {@code @PreAuthorize}, so authorization is declared with
 * standard Spring method security rather than a bespoke annotation and aspect.
 *
 * <p>Two forms, matching the two module scopes:</p>
 * <pre>{@code
 * // SYSTEM-scope module (Users, Roles, Projects, Audit Logs, Dashboard)
 * @PreAuthorize("hasPermission('ROLES', 'CREATE')")
 *
 * // PROJECT-scope module - the project id comes from the request
 * @PreAuthorize("hasPermission(#projectId, 'CONNECTIONS', 'CREATE')")
 * @PreAuthorize("hasPermission(#request.data.projectId, 'CONNECTIONS', 'UPDATE')")
 * }</pre>
 *
 * <p>Fails closed: an unauthenticated caller, an unknown module code, or an unparseable action all
 * deny. Using the two-argument form on a PROJECT-scope module therefore denies as well, since that
 * module's grants only ever resolve within a project.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppPermissionEvaluator implements PermissionEvaluator {

    private final PermissionChecker permissionChecker;

    /** SYSTEM scope: {@code hasPermission('ROLES', 'CREATE')} - target is the module code. */
    @Override
    public boolean hasPermission(Authentication authentication, Object targetDomainObject, Object permission) {
        return evaluate(authentication, null, targetDomainObject, permission);
    }

    /** PROJECT scope: {@code hasPermission(#projectId, 'CONNECTIONS', 'CREATE')}. */
    @Override
    public boolean hasPermission(Authentication authentication, Serializable targetId, String targetType,
                                 Object permission) {
        return evaluate(authentication, targetId, targetType, permission);
    }

    private boolean evaluate(Authentication authentication, Object projectIdCandidate, Object moduleCode,
                             Object permission) {
        Long userId = resolveUserId(authentication);
        if (userId == null || moduleCode == null || permission == null) {
            return false;
        }

        PermissionAction action = parseAction(permission);
        if (action == null) {
            return false;
        }

        return permissionChecker.hasPermission(userId, toProjectId(projectIdCandidate),
                moduleCode.toString(), action);
    }

    private Long resolveUserId(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        return authentication.getPrincipal() instanceof AuthenticatedDetail detail ? detail.getId() : null;
    }

    /** Accepts a Long or anything numeric-looking, since SpEL may hand over an Integer or String. */
    private Long toProjectId(Object candidate) {
        if (candidate == null) {
            return null;
        }
        if (candidate instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.valueOf(candidate.toString());
        } catch (NumberFormatException e) {
            log.warn("Ignoring non-numeric project id '{}' in a permission check; treating as system scope.",
                    candidate);
            return null;
        }
    }

    private PermissionAction parseAction(Object permission) {
        if (permission instanceof PermissionAction action) {
            return action;
        }
        try {
            return PermissionAction.valueOf(permission.toString().toUpperCase());
        } catch (IllegalArgumentException e) {
            // A typo in the expression must never accidentally grant access.
            log.warn("Unknown permission action '{}' in a @PreAuthorize expression; denying.", permission);
            return null;
        }
    }
}
