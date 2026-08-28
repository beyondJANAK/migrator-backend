package com.migrator.app.service.migration;

import com.migrator.app.dto.res.migration.RunProgressRes;
import com.migrator.app.entity.migration.MigrationRun;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Live progress over STOMP (the project plan's callout #7).
 *
 * <p>Pushed rather than polled, which was the user's call and is the right one: a progress bar that
 * polls is either stale or is a request per second per viewer, and a run that finishes between two
 * polls looks stuck until the next one.</p>
 *
 * <p><b>Throttled.</b> A batch of a thousand rows can complete in milliseconds, and publishing every
 * one would flood the broker with frames nobody can read - the browser cannot paint faster than the
 * eye anyway. So updates go out at most a few times a second, with one exception: a change of
 * status is always sent immediately. "Finished", "paused" and "failed" are the frames that must
 * never be the one that got dropped.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RunProgressPublisher {

    /** About four frames a second - faster than a person reads, slower than the engine works. */
    private static final long MIN_INTERVAL_MS = 250;

    private final SimpMessagingTemplate messagingTemplate;
    /** Last publish time per run, so one busy run cannot starve another's updates. */
    private final Map<Long, Long> lastPublishedAt = new ConcurrentHashMap<>();
    private final Map<Long, String> lastStatus = new ConcurrentHashMap<>();

    /** Sends an update unless one went out too recently and nothing important changed. */
    public void publish(MigrationRun run, String currentTable) {
        String status = run.getStatus().name();
        boolean statusChanged = !status.equals(lastStatus.get(run.getId()));
        long now = System.currentTimeMillis();
        long previous = lastPublishedAt.getOrDefault(run.getId(), 0L);

        if (!statusChanged && now - previous < MIN_INTERVAL_MS) {
            return;
        }
        lastPublishedAt.put(run.getId(), now);
        lastStatus.put(run.getId(), status);
        send(run, currentTable);
    }

    /** Sends unconditionally. For the frames that must arrive: started, paused, finished, failed. */
    public void publishNow(MigrationRun run, String currentTable) {
        lastPublishedAt.put(run.getId(), System.currentTimeMillis());
        lastStatus.put(run.getId(), run.getStatus().name());
        send(run, currentTable);
    }

    /** Forgets a finished run, so the throttling state does not grow for the life of the process. */
    public void forget(Long runId) {
        lastPublishedAt.remove(runId);
        lastStatus.remove(runId);
    }

    private void send(MigrationRun run, String currentTable) {
        try {
            messagingTemplate.convertAndSend("/topic/migrations/" + run.getId(),
                    RunProgressRes.builder()
                            .runId(run.getId())
                            .status(run.getStatus())
                            .currentTable(currentTable)
                            .totalRows(run.getTotalRows())
                            .processedRows(run.getProcessedRows())
                            .successRows(run.getSuccessRows())
                            .failedRows(run.getFailedRows())
                            .skippedRows(run.getSkippedRows())
                            .build());
        } catch (RuntimeException e) {
            // A broker that is not listening must never stop a migration. The run's own rows are
            // the record; this is a convenience on top of them.
            log.debug("Could not publish progress for run {}: {}", run.getId(), e.getMessage());
        }
    }
}
