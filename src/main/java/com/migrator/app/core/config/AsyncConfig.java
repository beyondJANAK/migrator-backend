package com.migrator.app.core.config;

import com.migrator.app.core.context.RequestUrn;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.util.Map;
import java.util.concurrent.Executor;

/**
 * Bounded executor reserved for the migration engine (a later slice). Declared now so the
 * bean name is stable: "migrationExecutor", core=2, max=4, queue=50 - matches the project
 * plan's callout #3 (in-process job slots, no external broker needed for MVP).
 */
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig {

    @Bean
    public ThreadPoolTaskScheduler taskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("maintenance-");
        return scheduler;
    }

    @Bean
    public ThreadPoolTaskScheduler connectionHealthTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("connection-health-");
        return scheduler;
    }

    @Bean(name = "migrationExecutor")
    public Executor migrationExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("migration-exec-");
        executor.setTaskDecorator(task -> {
            Map<String, String> context = RequestUrn.capture();
            return () -> {
                RequestUrn.restore(context);
                try {
                    task.run();
                } finally {
                    RequestUrn.restore(null);
                }
            };
        });
        executor.initialize();
        return executor;
    }
}
