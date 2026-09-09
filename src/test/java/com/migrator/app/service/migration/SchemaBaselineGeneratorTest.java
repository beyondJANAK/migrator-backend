package com.migrator.app.service.migration;

import jakarta.persistence.Entity;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

/** Maintenance utility: regenerate only when deliberately creating a new baseline. */
class SchemaBaselineGeneratorTest {
    @Test @EnabledIfSystemProperty(named="generateBaseline",matches="true")
    void generate() throws Exception {
        var registry=new StandardServiceRegistryBuilder()
            .applySetting("hibernate.dialect","org.hibernate.dialect.PostgreSQLDialect")
            .applySetting("hibernate.boot.allow_jdbc_metadata_access",false)
            .applySetting("hibernate.physical_naming_strategy","org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy")
            .applySetting("jakarta.persistence.schema-generation.scripts.action","create")
            .applySetting("jakarta.persistence.schema-generation.scripts.create-target","/tmp/migrator-baseline.sql")
            .applySetting("hibernate.hbm2ddl.delimiter",";").build();
        try {
            var sources=new MetadataSources(registry);
            var scanner=new ClassPathScanningCandidateComponentProvider(false);
            scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
            for (var bean:scanner.findCandidateComponents("com.migrator.app.entity")) sources.addAnnotatedClass(Class.forName(bean.getBeanClassName()));
            try(var factory=sources.buildMetadata().buildSessionFactory()) { Assertions.assertNotNull(factory); }
        } finally { StandardServiceRegistryBuilder.destroy(registry); }
    }
}
