package com.migrator.app.core.config;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Set;

/** Fail before serving requests if development credentials were copied into production. */
@Component
@RequiredArgsConstructor
public class ProductionConfigurationGuard {

    private final Environment environment;

    @PostConstruct
    public void validate() {
        if (environment.matchesProfiles("dev", "test")) return;
        Set<String> known = Set.of("1C7cnAh5/b0SmDWVxH0/oA3Am8f3H15q384xnyX8Chg=","yjB5HfmXG7MjxndQHGG1I+8EdgqFvDK67vlTdm70cJg=","dH2OlYtSYyV/6FojNd/m4qnJ949lds7ObmG+u1bpEyI=","postgres","minioadmin","admin123");
        for (String key : Set.of("jwt.secret-key","jwt.refresh-key","app.encryption-key","spring.datasource.password","minio.secret-key")) {
            String value = environment.getProperty(key);
            if (value == null || value.isBlank() || known.contains(value))
                throw new IllegalStateException("Configure a non-development secret for " + key);
        }
        String bootstrap = environment.getProperty("app.bootstrap-password", environment.getProperty("APP_BOOTSTRAP_PASSWORD", ""));
        if (!bootstrap.isBlank() && (bootstrap.length() < 16 || known.contains(bootstrap)))
            throw new IllegalStateException("APP_BOOTSTRAP_PASSWORD must contain at least 16 characters and cannot be a development password.");
        String origins = environment.getProperty("app.cors.allowed-origins", "");
        if (origins.isBlank() || origins.contains("*"))
            throw new IllegalStateException("Configure explicit production CORS origins.");
    }
}
