package com.migrator.app.service.migration;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class InterruptedRunRecovery {

    private final MigrationRunService runService;

    @EventListener(ApplicationReadyEvent.class)
    public void recover() {
        try {
            int recovered = runService.recoverInterruptedRuns();
            if (recovered > 0) {
                log.warn("Marked {} interrupted migration run(s) as paused; they can be resumed.",
                        recovered);
            }
        } catch (RuntimeException e) {
            // Never stop the application from starting over this. An un-recovered run is a nuisance;
            // an application that will not boot is an outage.
            log.error("Could not recover interrupted migration runs: {}", e.getMessage(), e);
        }
    }
}
