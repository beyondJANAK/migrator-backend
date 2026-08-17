package com.migrator.app.core.security.permission;

import com.migrator.app.enums.rbac.ModuleCode;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Gates a save endpoint on CREATE or UPDATE, decided from the request itself: the house pattern is
 * one {@code POST} per resource that inserts when the body carries no id and updates when it does,
 * so which permission applies is not known until the body is read.
 *
 * <pre>{@code
 * @RequiresSavePermission(module = ModuleCode.PROJECTS)
 * public ... saveProject(@Valid @RequestBody GlobalApiReq<ProjectReq> request) { ... }
 *
 * @RequiresSavePermission(module = ModuleCode.CONNECTIONS, project = "#projectId")
 * public ... saveConnection(@PathVariable Long projectId, @Valid @RequestBody ... request) { ... }
 * }</pre>
 *
 * <p>It expands to the two-branch expression these endpoints used to spell out. The default
 * {@link #id()} assumes the house naming - a parameter called {@code request} wrapping a body with
 * an {@code id} - and can be pointed elsewhere when an endpoint differs.</p>
 *
 * <p>The expression below is a template, not a finished expression, so an IDE that parses it as
 * SpEL reports the unquoted placeholders as unresolvable variables - hence the suppression. They
 * are replaced with these attributes' values before anything parses it.</p>
 */
@Documented
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@SuppressWarnings("SpringElInspection")
@PreAuthorize(
        "({id} == null and hasPermission({project}, '{module}', 'CREATE'))"
        + " or ({id} != null and hasPermission({project}, '{module}', 'UPDATE'))"
)
public @interface RequiresSavePermission {

    /** The screen being saved. */
    ModuleCode module();

    /**
     * SpEL for the project a PROJECT-scope grant is resolved in, normally {@code "#projectId"}.
     * The default, the literal {@code null}, means SYSTEM scope.
     */
    String project() default "null";

    /** SpEL for the id that decides insert from update. */
    String id() default "#request.data.id";
}
