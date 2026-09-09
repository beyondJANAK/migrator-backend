package com.migrator.app.core.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProductionConfigurationGuardTest {
    @Test void productionRejectsMissingAndKnownDevelopmentSecrets() {
        var environment=new MockEnvironment();environment.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class,()->new ProductionConfigurationGuard(environment).validate());
        for(String key:List.of("jwt.secret-key","jwt.refresh-key","app.encryption-key","spring.datasource.password","minio.secret-key")) environment.setProperty(key,"postgres");
        assertThrows(IllegalStateException.class,()->new ProductionConfigurationGuard(environment).validate());
    }
    @Test void explicitDevelopmentProfileAllowsLocalDefaults() {
        var environment=new MockEnvironment();environment.setActiveProfiles("dev");
        assertDoesNotThrow(()->new ProductionConfigurationGuard(environment).validate());
    }
}
