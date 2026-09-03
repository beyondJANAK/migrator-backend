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
 * Gates an endpoint on a module permission: may this user perform this action on this screen.
 *
 * <pre>{@code
 * @RequiresPermission(module = ModuleCode.CONNECTIONS, action = PermissionAction.VIEW)
 *
 * // several actions: holding any one of them is enough
 * @RequiresPermission(module = ModuleCode.CONNECTIONS,
 *                     action = {PermissionAction.CREATE, PermissionAction.UPDATE})
 * }</pre>
 *
 * <h3>It says nothing about which project</h3>
 * <p>A permission is a role's grant on a module — four actions on a screen — and that is all this
 * asks. <b>Whether the caller may reach a particular project is a different question with a
 * different answer</b>, and it used to be answered here: the annotation took a {@code project}
 * expression and the evaluator resolved membership as part of the same check.</p>
 *
 * <p>Conflating the two was wrong in a way that showed. It made every endpoint restate its project
 * in a SpEL string, so a new endpoint could silently omit it and be unguarded with nothing failing.
 * It made a permission mean two things at once, so "does this role grant CONNECTIONS:VIEW" could
 * not be answered without also knowing where. And it pushed the same conflation into the frontend,
 * which grew a {@code canInProject} that needed the whole project list in the login payload to
 * evaluate.</p>
 *
 * <p>Project reachability is now {@code ProjectAccess}'s question, asserted by each project-scoped
 * service method at the top of the method that does the work. Not an interceptor either: a check in
 * a filter sits somewhere nobody reading the service would think to look, and cannot say anything
 * specific about what was refused.</p>
 */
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
