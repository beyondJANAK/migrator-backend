package com.migrator.app.core.security.permission;

import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Documented
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@SuppressWarnings("SpringElInspection")
@PreAuthorize("hasPermission('{module}', '{action}')")
public @interface RequiresPermission {

    /** The screen being acted on. */
    ModuleCode module();

    /** Holding any one of these is enough - they are alternatives, not a required set. */
    PermissionAction[] action();

}
