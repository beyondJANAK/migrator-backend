package com.migrator.app.service.rbac;

import com.migrator.app.core.exception.AccessDeniedException;
import com.migrator.app.core.security.permission.PermissionChecker;
import com.migrator.app.dto.res.rbac.PermissionGrant;
import com.migrator.app.entity.rbac.UserRole;
import com.migrator.app.enums.rbac.ModuleScope;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.repo.rbac.RolePermissionRepository;
import com.migrator.app.repo.rbac.UserRoleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Single source of truth for "may this user do X". Every permission decision - the init payload the
 * frontend renders from, and the server-side guard that actually enforces it - resolves through
 * here, so the two can never disagree.
 *
 * <p>Resolution is cached in Redis per user + scope, because the guard runs on every mutating
 * request and would otherwise cost a join per call. Cache entries are short-lived <i>and</i>
 * explicitly evicted whenever roles or grants change, so a permission revocation takes effect
 * immediately rather than after a TTL.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionService implements PermissionChecker {

    private static final String KEY_PREFIX = "perm:";
    private static final String SYSTEM_SCOPE_KEY = "system";
    private static final String SEPARATOR = ":";
    private static final String VALUE_DELIMITER = ",";
    private static final Duration CACHE_TTL = Duration.ofMinutes(30);
    /** Written when a user genuinely has no grants, so an empty result still caches (no stampede). */
    private static final String EMPTY_MARKER = "-";

    private final UserRoleRepository userRoleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final StringRedisTemplate redisTemplate;

    /** Permissions on SYSTEM-scope modules (Dashboard, Users, Roles, Projects list, Audit). */
    public Set<String> getSystemPermissions(Long userId) {
        return resolveCached(userId, null);
    }

    /** Permissions on PROJECT-scope modules, inside one project only. */
    public Set<String> getProjectPermissions(Long userId, Long projectId) {
        return resolveCached(userId, projectId);
    }

    /**
     * Backs {@code hasPermission(...)} in {@code @PreAuthorize} via
     * {@link com.migrator.app.core.security.permission.AppPermissionEvaluator}.
     *
     * @param projectId null to check a SYSTEM-scope module, otherwise the project the
     *                  PROJECT-scope module is being accessed in.
     */
    @Override
    public boolean hasPermission(Long userId, Long projectId, String moduleCode, PermissionAction action) {
        return resolveCached(userId, projectId).contains(permissionKey(moduleCode, action));
    }

    /**
     * Throwing form for checks inside service code, where an endpoint-level {@code @PreAuthorize}
     * isn't expressive enough (e.g. the project id is only known after loading a record).
     */
    public void assertPermission(Long userId, Long projectId, String moduleCode, PermissionAction action) {
        if (!hasPermission(userId, projectId, moduleCode, action)) {
            throw new AccessDeniedException(
                    "You do not have permission to %s %s.".formatted(action.name().toLowerCase(), moduleCode));
        }
    }

    /** The wire/cache format shared with the frontend: {@code MODULE:ACTION}. */
    public static String permissionKey(String moduleCode, PermissionAction action) {
        return moduleCode + SEPARATOR + action.name();
    }

    /** Raw grants for building the init payload (needs the module code grouping, not a flat set). */
    public List<PermissionGrant> resolveGrants(Long userId, Long projectId) {
        List<Long> roleIds = roleIdsFor(userId, projectId);
        if (roleIds.isEmpty()) {
            return List.of();
        }
        ModuleScope scope = projectId == null ? ModuleScope.SYSTEM : ModuleScope.PROJECT;
        return rolePermissionRepository.findGrants(roleIds, scope);
    }

    /** Call after changing a single user's role assignments. */
    public void evictUser(Long userId) {
        Set<String> keys = redisTemplate.keys(KEY_PREFIX + userId + SEPARATOR + "*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    /**
     * Call after changing a role's grants or a module definition - that can affect any user holding
     * the role, and resolving exactly who is more expensive than simply rebuilding on next request.
     */
    public void evictAll() {
        Set<String> keys = redisTemplate.keys(KEY_PREFIX + "*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    private Set<String> resolveCached(Long userId, Long projectId) {
        String cacheKey = cacheKey(userId, projectId);
        try {
            String cached = redisTemplate.opsForValue().get(cacheKey);
            if (cached != null) {
                return deserialize(cached);
            }
        } catch (Exception e) {
            // Redis being unavailable must degrade to a DB read, never to an authorization failure.
            log.warn("Permission cache read failed for {}, falling back to database: {}", cacheKey, e.getMessage());
            return resolveFromDatabase(userId, projectId);
        }

        Set<String> permissions = resolveFromDatabase(userId, projectId);
        try {
            redisTemplate.opsForValue().set(cacheKey, serialize(permissions), CACHE_TTL);
        } catch (Exception e) {
            log.warn("Permission cache write failed for {}: {}", cacheKey, e.getMessage());
        }
        return permissions;
    }

    private Set<String> resolveFromDatabase(Long userId, Long projectId) {
        List<PermissionGrant> grants = resolveGrants(userId, projectId);
        Set<String> permissions = new LinkedHashSet<>();
        for (PermissionGrant grant : grants) {
            permissions.add(permissionKey(grant.moduleCode(), grant.action()));
        }
        return permissions;
    }

    private List<Long> roleIdsFor(Long userId, Long projectId) {
        List<UserRole> assignments = projectId == null
                ? userRoleRepository.findSystemRoles(userId)
                : userRoleRepository.findProjectRoles(userId, projectId);
        return assignments.stream().map(UserRole::getRoleId).distinct().toList();
    }

    private String cacheKey(Long userId, Long projectId) {
        return KEY_PREFIX + userId + SEPARATOR + (projectId == null ? SYSTEM_SCOPE_KEY : projectId);
    }

    private String serialize(Set<String> permissions) {
        return permissions.isEmpty() ? EMPTY_MARKER : String.join(VALUE_DELIMITER, permissions);
    }

    private Set<String> deserialize(String cached) {
        if (EMPTY_MARKER.equals(cached)) {
            return Collections.emptySet();
        }
        return new LinkedHashSet<>(List.of(cached.split(VALUE_DELIMITER)));
    }
}
