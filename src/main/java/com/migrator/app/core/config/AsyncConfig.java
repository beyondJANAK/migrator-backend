package com.migrator.app.core.config;

import com.migrator.app.core.context.RequestUrn;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.Map;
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
        // The trace id lives in a thread local, so it has to be handed across deliberately -
        // otherwise a run's log lines lose the URN of the request that started it.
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
