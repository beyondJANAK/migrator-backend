package com.migrator.app.core.security.permission;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.exception.UnauthorizedException;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;

/**
 * Enforces {@link RequiresPermission} on controller methods. This is the real authorization gate;
 * the permissions the init API hands the frontend only decide what gets rendered.
 */
@Aspect
@Component
@RequiredArgsConstructor
public class PermissionAspect {

    private final PermissionChecker permissionChecker;
    private final AuthenticatedUser authenticatedUser;

    @Before("@annotation(requiresPermission)")
    public void checkPermission(JoinPoint joinPoint, RequiresPermission requiresPermission) {
        Long userId = authenticatedUser.getId();
        if (userId == null) {
            throw new UnauthorizedException("Authentication is required.");
        }
        Long projectId = resolveProjectId(joinPoint);
        permissionChecker.assertPermission(userId, projectId, requiresPermission.module(), requiresPermission.action());
    }

    /**
     * Finds the project this call is scoped to: an explicitly {@link ProjectId}-annotated argument
     * wins, otherwise the first {@link ProjectScoped} request DTO (unwrapping the
     * {@link GlobalApiReq} envelope, since bodies always arrive wrapped). Returns null for
     * system-scoped endpoints.
     */
    private Long resolveProjectId(JoinPoint joinPoint) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();
        Object[] args = joinPoint.getArgs();
        Annotation[][] paramAnnotations = method.getParameterAnnotations();

        for (int i = 0; i < args.length; i++) {
            for (Annotation annotation : paramAnnotations[i]) {
                if (annotation instanceof ProjectId && args[i] instanceof Long id) {
                    return id;
                }
            }
        }

        for (Object arg : args) {
            Object candidate = arg instanceof GlobalApiReq<?> envelope ? envelope.getData() : arg;
            if (candidate instanceof ProjectScoped scoped) {
                return scoped.getProjectId();
            }
        }
        return null;
    }
}
