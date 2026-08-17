package com.migrator.app.service.account;

import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.core.exception.AccessDeniedException;
import com.migrator.app.core.security.permission.PermissionChecker;
import com.migrator.app.dto.res.rbac.PermissionGrant;
import com.migrator.app.entity.rbac.UserRole;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.mapper.rbac.PermissionMapper;
import com.migrator.app.repo.project.ProjectMemberRepository;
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
import java.util.stream.Collectors;

/**
 * Single source of truth for "may this user do X". Every permission decision - the init payload the
 * frontend renders from, and the server-side guard that actually enforces it - resolves through
 * here, so the two can never disagree.
 *
 * <p>Two questions, deliberately kept apart:</p>
 * <ul>
 *   <li><b>What may they do?</b> Their roles say so, and roles are app-wide. A role grants
 *       {@code VIEW/CREATE/UPDATE/DELETE} per module, edited once on the Roles screen - never
 *       restated per project.</li>
 *   <li><b>Where does it apply?</b> Project membership says so. A user reaches a project only if
 *       assigned to it, and only the environments their assignment covers.</li>
 * </ul>
 *
 * <p>A PROJECT-scope check is therefore the <b>conjunction</b>: the role must grant the action
 * <i>and</i> the membership must reach the target. An administrator - anyone holding
 * {@code PROJECTS:VIEW} at system level, i.e. whoever administers the set of projects - bypasses
 * the membership half, since being enrolled by hand in every project to administer it would defeat
 * the point.</p>
 *
 * <p>Only the role half is cached in Redis: it is the part that costs a join, and it is keyed by
 * user alone now that it no longer varies by project. Membership is a single indexed existence
 * check. Cache entries are short-lived <i>and</i> explicitly evicted whenever roles or grants
 * change, so a revocation takes effect immediately rather than after a TTL.</p>
 */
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

    private final UserRoleRepository userRoleRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final PermissionMapper permissionMapper;
    private final StringRedisTemplate redisTemplate;

    /** Everything the user's roles grant, on every module, regardless of project. */
    public Set<String> getPermissions(Long userId) {
        return resolveCached(userId);
    }

    /**
     * Backs {@code hasPermission(...)} in {@code @PreAuthorize} via
     * {@link com.migrator.app.core.security.permission.AppPermissionEvaluator}.
     *
     * @param projectId null for a SYSTEM-scope module; otherwise the project being acted in, which
     *                  the caller must also be a member of.
     */
    @Override
    public boolean hasPermission(Long userId, Long projectId, String moduleCode, PermissionAction action) {
        if (!holdsGrant(userId, moduleCode, action)) {
            return false;
        }
        return projectId == null || canReachProject(userId, projectId);
    }

    /**
     * Environment-level check, for actions that target one environment's contents (connections,
     * migration runs). Written against this bean directly, since Spring's {@code hasPermission}
     * takes at most three arguments:
     * {@code @PreAuthorize("@permissionService.hasEnvironmentPermission(...)")}.
     */
    public boolean hasEnvironmentPermission(Long userId, Long projectId, Long environmentId,
                                            String moduleCode, PermissionAction action) {
        if (!holdsGrant(userId, moduleCode, action)) {
            return false;
        }
        if (administersProjects(userId)) {
            return true;
        }
        return environmentId == null
                ? projectMemberRepository.isMember(userId, projectId)
                : projectMemberRepository.coversEnvironment(userId, projectId, environmentId);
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

    /** Whether the user may work in this project at all - membership, or app-wide administration. */
    public boolean canReachProject(Long userId, Long projectId) {
        return administersProjects(userId) || projectMemberRepository.isMember(userId, projectId);
    }

    /** Whether the user's assignment reaches one environment. */
    public boolean canReachEnvironment(Long userId, Long projectId, Long environmentId) {
        return administersProjects(userId)
                || projectMemberRepository.coversEnvironment(userId, projectId, environmentId);
    }

    /**
     * Administering the set of projects implies reaching all of them. Expressed as
     * {@code PROJECTS:VIEW} rather than a hardcoded role so it stays configurable.
     */
    public boolean administersProjects(Long userId) {
        return holdsGrant(userId, ModuleCode.PROJECTS.code(), PermissionAction.VIEW);
    }

    /** The wire/cache format shared with the frontend: {@code MODULE:ACTION}. */
    public static String permissionKey(String moduleCode, PermissionAction action) {
        return moduleCode + SEPARATOR + action.name();
    }

    /** Raw grants for building the init payload (needs the module code grouping, not a flat set). */
    public List<PermissionGrant> resolveGrants(Long userId) {
        List<Long> roleIds = userRoleRepository.findRoles(userId).stream()
                .map(UserRole::getRoleId).distinct().toList();
        if (roleIds.isEmpty()) {
            return List.of();
        }
        String roleIdList = roleIds.stream().map(String::valueOf).collect(Collectors.joining(VALUE_DELIMITER));
        return permissionMapper.findGrants(roleIdList);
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
        Set<String> keys = redisTemplate.keys(pattern);
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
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
