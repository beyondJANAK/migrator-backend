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

@Slf4j
@Component
@RequiredArgsConstructor
public class AppPermissionEvaluator implements PermissionEvaluator {

    private final PermissionChecker permissionChecker;

    @Override
    public boolean hasPermission(Authentication authentication, Object targetDomainObject, Object permission) {
        return evaluate(authentication, targetDomainObject, permission);
    }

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
