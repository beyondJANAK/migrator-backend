package com.migrator.app.service.account;

import com.migrator.app.core.security.permission.PermissionChecker;
import com.migrator.app.dto.res.rbac.PermissionGrant;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.mapper.rbac.PermissionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionService implements PermissionChecker {

    private static final String KEY_PREFIX = "perm:";
    private static final String SEPARATOR = ":";
    private static final String VALUE_DELIMITER = ",";
    private static final Duration CACHE_TTL = Duration.ofMinutes(30);
    /** Written when a user genuinely has no grants, so an empty result still caches (no stampede). */
    private static final String EMPTY_MARKER = "-";

    private final PermissionMapper permissionMapper;
    private final StringRedisTemplate redisTemplate;

    /** Everything the user's roles grant, on every module, regardless of project. */
    public Set<String> getPermissions(Long userId) {
        return resolveCached(userId);
    }

    @Override
    public boolean hasPermission(Long userId, String moduleCode, PermissionAction action) {
        return holdsGrant(userId, moduleCode, action);
    }

    /** The wire/cache format shared with the frontend: {@code MODULE:ACTION}. */
    public static String permissionKey(String moduleCode, PermissionAction action) {
        return moduleCode + SEPARATOR + action.name();
    }

    /** Resolves active assignments and grants for authorization cache refreshes. */
    public List<PermissionGrant> resolveGrants(Long userId) {
        return permissionMapper.findGrants(userId);
    }

    /** Call after changing a single user's roles. */
    public void evictUser(Long userId) {
        deleteKeys(KEY_PREFIX + userId);
    }

    /**
     * Call after changing a role's grants or a module definition - that can affect any user holding
     * the role, and resolving exactly who is more expensive than simply rebuilding on next request.
     */
    public void evictAll() {
        deleteKeys(KEY_PREFIX + "*");
    }

    private boolean holdsGrant(Long userId, String moduleCode, PermissionAction action) {
        return resolveCached(userId).contains(permissionKey(moduleCode, action));
    }

    private Set<String> resolveCached(Long userId) {
        String cacheKey = KEY_PREFIX + userId;
        try {
            String cached = redisTemplate.opsForValue().get(cacheKey);
            if (cached != null) {
                return deserialize(cached);
            }
        } catch (Exception e) {
            // Redis being unavailable must degrade to a DB read, never to an authorization failure.
            log.warn("Permission cache read failed for {}, falling back to database: {}", cacheKey, e.getMessage());
            return resolveFromDatabase(userId);
        }

        Set<String> permissions = resolveFromDatabase(userId);
        try {
            redisTemplate.opsForValue().set(cacheKey, serialize(permissions), CACHE_TTL);
        } catch (Exception e) {
            log.warn("Permission cache write failed for {}: {}", cacheKey, e.getMessage());
        }
        return permissions;
    }

    private Set<String> resolveFromDatabase(Long userId) {
        Set<String> permissions = new LinkedHashSet<>();
        for (PermissionGrant grant : resolveGrants(userId)) {
            permissions.add(permissionKey(grant.getModuleCode(), grant.getAction()));
        }
        return permissions;
    }

    private void deleteKeys(String pattern) {
        Runnable invalidate = () -> {
            try (var cursor = redisTemplate.scan(ScanOptions.scanOptions()
                    .match(pattern).count(500).build())) {
                List<String> batch = new ArrayList<>();
                while (cursor.hasNext()) {
                    batch.add(cursor.next());
                    if (batch.size() == 500) { redisTemplate.delete(batch); batch.clear(); }
                }
                if (!batch.isEmpty()) redisTemplate.delete(batch);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override public void afterCommit() { invalidate.run(); }
                });
        } else invalidate.run();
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
