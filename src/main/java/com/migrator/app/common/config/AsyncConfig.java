package com.migrator.app.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * Bounded executor reserved for the migration engine (a later slice). Declared now so the
 * bean name is stable: "migrationExecutor", core=2, max=4, queue=50 - matches the project
 * plan's callout #3 (in-process job slots, no external broker needed for MVP).
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    @Bean(name = "migrationExecutor")
    public Executor migrationExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("migration-exec-");
        executor.initialize();
        return executor;
    }
}
