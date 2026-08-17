package com.migrator.app.core.security.permission;

import com.migrator.app.core.dto.AuthenticatedDetail;
import com.migrator.app.enums.rbac.PermissionAction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.PermissionEvaluator;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Backs {@code hasPermission(...)} inside {@code @PreAuthorize}, so authorization is declared with
 * standard Spring method security rather than a bespoke annotation and aspect.
 *
 * <p>Endpoints do not write these expressions out; they use {@link RequiresPermission} and
 * {@link RequiresSavePermission}, which expand to them. The forms produced are:</p>
 * <pre>{@code
 * // SYSTEM-scope module (Users, Roles, Projects, Audit Logs, Dashboard)
 * hasPermission(null, 'ROLES', 'CREATE')
 *
 * // PROJECT-scope module - the project id comes from the request
 * hasPermission(#projectId, 'CONNECTIONS', 'CREATE')
 *
 * // alternatives - holding either action is enough
 * hasPermission(#projectId, 'CONNECTIONS', 'CREATE,UPDATE')
 * }</pre>
 *
 * <p>Fails closed: an unauthenticated caller, an unknown module code, or an unparseable action all
 * deny. Omitting the project id on a PROJECT-scope module therefore denies as well, since that
 * module's grants only ever resolve within a project.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppPermissionEvaluator implements PermissionEvaluator {

    private final PermissionChecker permissionChecker;

    /** Two-argument form: {@code hasPermission('ROLES', 'CREATE')} - target is the module code. */
    @Override
    public boolean hasPermission(Authentication authentication, Object targetDomainObject, Object permission) {
        return evaluate(authentication, null, targetDomainObject, permission);
    }

    /** Three-argument form: {@code hasPermission(#projectId, 'CONNECTIONS', 'CREATE')}. */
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

        List<PermissionAction> actions = parseActions(permission);
        if (actions.isEmpty()) {
            return false;
        }

        Long projectId = toProjectId(projectIdCandidate);
        return actions.stream().anyMatch(action ->
                permissionChecker.hasPermission(userId, projectId, moduleCode.toString(), action));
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

    /**
     * One action, or several comma separated - {@code RequiresPermission} renders an array of them
     * that way. They are alternatives: holding any one is enough, which is what "this is the same
     * act whether the form is new or an edit" means at the call site.
     *
     * <p>Empty means deny: one unreadable action poisons the whole list rather than quietly
     * granting on the ones that did parse.</p>
     */
    private List<PermissionAction> parseActions(Object permission) {
        if (permission instanceof PermissionAction action) {
            return List.of(action);
        }
        List<PermissionAction> actions = new ArrayList<>();
        for (String candidate : permission.toString().split(",")) {
            try {
                actions.add(PermissionAction.valueOf(candidate.trim().toUpperCase()));
            } catch (IllegalArgumentException e) {
                // A typo in the expression must never accidentally grant access.
                log.warn("Unknown permission action '{}' in a @PreAuthorize expression; denying.", candidate);
                return List.of();
            }
        }
        return actions;
    }
}
