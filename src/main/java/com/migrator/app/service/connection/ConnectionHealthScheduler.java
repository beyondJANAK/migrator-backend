package com.migrator.app.service.connection;

import com.migrator.app.mapper.connection.ConnectionCheckMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class ConnectionHealthScheduler {
    private final ConnectionCheckMapper checks;
    private final ConnectionCheckService service;
    @Value("${app.connection-health.enabled:true}")
    private boolean enabled;
    @Value("${app.connection-health.retention-days:30}")
    private int retentionDays;
    private long afterId;

    @Scheduled(scheduler = "connectionHealthTaskScheduler", fixedDelayString = "${app.connection-health.interval-ms:300000}", initialDelayString = "${app.connection-health.initial-delay-ms:60000}")
    public void probe() {
        if (!enabled) return;
        var ids = checks.nextBatch(afterId);
        if (ids.isEmpty()) { afterId = 0; ids = checks.nextBatch(0); }
        for (Long id : ids) {
            try { service.checkSaved(id, "SCHEDULED", null); }
            catch (RuntimeException exception) { log.warn("Could not record health check for connection {}", id); }
            afterId = id;
        }
        if (ids.size() < 50) afterId = 0;
    }

    @Scheduled(fixedDelayString = "3600000", initialDelayString = "120000")
    public void purge() {
        checks.purge(Math.max(1, retentionDays));
    }
}
