package com.migrator.app.core.security.permission;

import com.migrator.app.enums.rbac.ModuleCode;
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
@PreAuthorize(
        "({id} == null and hasPermission('{module}', 'CREATE'))"
        + " or ({id} != null and hasPermission('{module}', 'UPDATE'))"
)
public @interface RequiresSavePermission {

    /** The screen being saved. */
    ModuleCode module();

    /** SpEL for the id that decides insert from update. */
    String id() default "#request.data.id";
}
