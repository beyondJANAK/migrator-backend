package com.migrator.app.core.security.permission;

import com.migrator.app.enums.rbac.PermissionAction;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares the permission a controller endpoint requires. Enforced by {@link PermissionAspect} -
 * the frontend hiding a button is a UX affordance, this is the actual gate.
 *
 * <p>For a {@code PROJECT}-scope module the aspect needs to know <i>which</i> project the call is
 * about; it finds that id from (in order) a {@link ProjectId}-annotated parameter, or a request DTO
 * implementing {@link ProjectScoped}. If neither is present the check is treated as system-scoped.</p>
 *
 * <pre>{@code
 * @RequiresPermission(module = ModuleCodes.CONNECTIONS, action = PermissionAction.CREATE)
 * @PostMapping
 * public ResponseEntity<GlobalApiRes<?>> save(@Valid @RequestBody GlobalApiReq<ConnectionReq> req) { ... }
 * }</pre>
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresPermission {

    /** Module code, e.g. {@code "CONNECTIONS"} - must match a row in {@code app_modules}. */
    String module();

    PermissionAction action();
}
