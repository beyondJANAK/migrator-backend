package com.migrator.app.core.security.permission;

import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.enums.rbac.PermissionAction;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Gates an endpoint on a module permission, with the module and action given as enums rather than
 * as text inside a SpEL string.
 *
 * <pre>{@code
 * // SYSTEM-scope module
 * @RequiresPermission(module = ModuleCode.PROJECTS, action = PermissionAction.VIEW)
 *
 * // PROJECT-scope module: the project comes from the path
 * @RequiresPermission(module = ModuleCode.CONNECTIONS, action = PermissionAction.VIEW,
 *                     project = "#projectId")
 *
 * // several actions: holding any one of them is enough
 * @RequiresPermission(module = ModuleCode.CONNECTIONS, project = "#projectId",
 *                     action = {PermissionAction.CREATE, PermissionAction.UPDATE})
 * }</pre>
 *
 * <p>This is still ordinary Spring method security - it is a meta-annotation over
 * {@link PreAuthorize} whose placeholders Spring Security fills in from the attributes below
 * (enabled by the {@code AnnotationTemplateExpressionDefaults} bean in
 * {@link MethodSecurityConfig}). The expression it expands to is exactly what used to be written
 * out by hand; what changes is that a typo can no longer reach runtime.</p>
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
        "({orProjectAdmin} and hasPermission(null, 'PROJECTS', 'UPDATE'))"
        + " or hasPermission({project}, '{module}', '{action}')"
)
public @interface RequiresPermission {

    /** The screen being acted on. */
    ModuleCode module();

    /** Holding any one of these is enough - they are alternatives, not a required set. */
    PermissionAction[] action();

    /**
     * SpEL for the project a PROJECT-scope grant is resolved in, normally {@code "#projectId"}.
     * The default, the literal {@code null}, means SYSTEM scope.
     */
    String project() default "null";

    /**
     * Also admit anyone who can update projects. For the option/dropdown endpoints an admin needs
     * while assigning members: choosing which environment to confine someone to needs the list of
     * environments, and that must not require handing them the Environments screen as well.
     */
    boolean orProjectAdmin() default false;
}
