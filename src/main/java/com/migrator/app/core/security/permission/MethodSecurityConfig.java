package com.migrator.app.core.security.permission;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.security.access.expression.method.DefaultMethodSecurityExpressionHandler;
import org.springframework.security.access.expression.method.MethodSecurityExpressionHandler;
import org.springframework.security.core.annotation.AnnotationTemplateExpressionDefaults;

/**
 * Wires {@link AppPermissionEvaluator} into method security so {@code hasPermission(...)} inside
 * {@code @PreAuthorize} resolves against this application's RBAC tables.
 *
 * <p>{@code @EnableMethodSecurity} itself lives on {@code SecurityConfig}.</p>
 */
@Configuration
@RequiredArgsConstructor
public class MethodSecurityConfig {

    private final AppPermissionEvaluator permissionEvaluator;

    /**
     * Marked infrastructure-role so Spring doesn't try to apply post-processors (including method
     * security itself) to it - the expression handler is needed while security is still being built.
     */
    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    public MethodSecurityExpressionHandler methodSecurityExpressionHandler() {
        DefaultMethodSecurityExpressionHandler handler = new DefaultMethodSecurityExpressionHandler();
        handler.setPermissionEvaluator(permissionEvaluator);
        return handler;
    }

    /**
     * Turns on placeholder resolution inside meta-annotated {@code @PreAuthorize} expressions,
     * which is what lets {@link RequiresPermission} and {@link RequiresSavePermission} carry enums
     * instead of loose text. Without this bean those annotations would be applied literally, with
     * {@code '{module}'} as the module code - so it is load-bearing, not a convenience.
     */
    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    public AnnotationTemplateExpressionDefaults annotationTemplateExpressionDefaults() {
        return new AnnotationTemplateExpressionDefaults();
    }
}
