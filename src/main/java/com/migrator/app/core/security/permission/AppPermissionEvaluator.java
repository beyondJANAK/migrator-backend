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
 * {@link RequiresSavePermission}, which expand to them. Two arguments, always - a module and an
 * action:</p>
 * <pre>{@code
 * hasPermission('ROLES', 'CREATE')
 *
 * // alternatives - holding either action is enough
 * hasPermission('CONNECTIONS', 'CREATE,UPDATE')
 * }</pre>
 *
 * <p>There is no project argument, and no null standing in for one. A permission is a module and an
 * action, and it means the same thing in every project; which projects a user may open is
 * {@code ProjectAccess}'s question, asserted inside the API methods that take a project id.</p>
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

    /**
     * The form every annotation uses: {@code hasPermission('ROLES', 'CREATE')}.
     *
     * <p>Two arguments because a permission has two parts - a module and an action. It used to be
     * called with three, the first a project id, back when a permission meant "this action on this
     * module <em>in this project</em>". Project access is {@code ProjectAccess}'s now, asserted
     * inside the API methods, so there is no third thing to pass and no null standing in for it.</p>
     */
    @Override
    public boolean hasPermission(Authentication authentication, Object targetDomainObject, Object permission) {
        return evaluate(authentication, targetDomainObject, permission);
    }

    /**
     * The three-argument form, which nothing in this application uses.
     *
     * <p>Implemented only because {@code PermissionEvaluator} declares it, and it <b>denies</b>
     * rather than quietly ignoring the extra argument. An expression reaching this overload is one
     * written against the old project-scoped shape; answering it as though the first argument were
     * meaningless would let that expression look like it still worked.</p>
     */
    @Override
    public boolean hasPermission(Authentication authentication, Serializable targetId, String targetType,
                                 Object permission) {
        log.warn("Refusing a three-argument hasPermission({}, {}, {}): a permission is a module and "
                + "an action. Project access belongs in the service, via ProjectAccess.",
                targetId, targetType, permission);
        return false;
    }

    private boolean evaluate(Authentication authentication, Object moduleCode, Object permission) {
        Long userId = resolveUserId(authentication);
        if (userId == null || moduleCode == null || permission == null) {
            return false;
        }

        List<PermissionAction> actions = parseActions(permission);
        if (actions.isEmpty()) {
            return false;
        }

        return actions.stream().anyMatch(action ->
                permissionChecker.hasPermission(userId, moduleCode.toString(), action));
    }

    private Long resolveUserId(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        return authentication.getPrincipal() instanceof AuthenticatedDetail detail ? detail.getId() : null;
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
