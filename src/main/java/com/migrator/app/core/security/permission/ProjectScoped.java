package com.migrator.app.core.security.permission;

/**
 * Implemented by request DTOs that carry the project their operation belongs to, so
 * {@link PermissionAspect} can scope the permission check without every endpoint needing an
 * explicit {@link ProjectId} parameter.
 */
public interface ProjectScoped {

    Long getProjectId();
}
