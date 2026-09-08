package com.migrator.app.core.config.auditing;

import com.migrator.app.core.dto.AuthenticatedDetail;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

@Configuration
@EnableJpaAuditing(auditorAwareRef = "auditorProvider")
public class AuditorsInfo {
    @Bean
    public AuditorAware<Long> auditorProvider() {
        return () -> {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null || !auth.isAuthenticated() || auth.getPrincipal() == null
                    || "anonymousUser".equals(auth.getPrincipal())) {
                return Optional.empty();
            }
            Object principal = auth.getPrincipal();
            if (principal instanceof AuthenticatedDetail detail) {
                return Optional.ofNullable(detail.getId());
            }
            if (principal instanceof Number number) {
                return Optional.of(number.longValue());
            }
            return Optional.empty();
        };
    }
}
