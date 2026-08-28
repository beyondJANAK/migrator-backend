package com.migrator.app.service.migration;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Tidies up runs the application was executing when it last stopped.
 *
 * <p>A row saying RUNNING with no thread behind it is a lie that never corrects itself. Worse, it is
 * a sticky one: the "a run of this profile is already in progress" guard believes it, so the profile
 * can never be run again until somebody edits the database by hand.</p>
 *
 * <p>They are moved to PAUSED rather than FAILED, because that is what they actually are. The
 * checkpoints are on their table rows and the identity map holds every key written so far, so a
 * resume continues from exactly where the process died. Calling them failed would be both wrong and
 * a nudge towards starting again from the beginning.</p>
 *
 * <p>On {@code ApplicationReadyEvent} rather than at bean construction, so it runs once the context
 * is fully up and the repositories are genuinely usable.</p>
 */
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
