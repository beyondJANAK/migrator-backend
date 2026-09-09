package com.migrator.app.service.notification;

import com.migrator.app.core.enums.NotificationChannel;
import com.migrator.app.core.enums.NotificationTemplateName;
import com.migrator.app.core.messaging.NotificationEvent;
import com.migrator.app.core.messaging.NotificationPublisher;
import com.migrator.app.dto.res.migration.RetryOutcomeRes;
import com.migrator.app.entity.migration.MigrationRun;
import com.migrator.app.enums.migration.MigrationStatus;
import com.migrator.app.repo.project.ProjectRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class MigrationNotifier {

    private final NotificationPublisher publisher;
    private final ProjectRepository projectRepository;

    public void started(MigrationRun run) {
        try {
            publish(run.getCreatedBy(), NotificationTemplateName.MIGRATION_STARTED,
                    name(run) + " started",
                    describeTarget(run) + " · " + count(run.getTotalRows()) + " rows to migrate",
                    run);
        } catch (RuntimeException e) {
            swallow(run, e);
        }
    }

    public void finished(MigrationRun run) {
        try {
            if (run.getStatus() == MigrationStatus.COMPLETED) {
                completed(run);
            } else if (run.getStatus() == MigrationStatus.FAILED) {
                failed(run);
            }
            // Paused and cancelled say nothing - see the class note.
        } catch (RuntimeException e) {
            swallow(run, e);
        }
    }

    public void retryCompleted(Long userId, Long projectId, Long runId, String profileName,
                               RetryOutcomeRes outcome) {
        try {
            String body = count(outcome.getResolved()) + " of " + count(outcome.getAttempted())
                    + " records went through"
                    + (outcome.getDependenciesRequeued() > 0
                            ? ", unblocking " + count(outcome.getDependenciesRequeued()) + " more"
                            : "")
                    + (outcome.getRemaining() > 0
                            ? " · " + count(outcome.getRemaining()) + " still open"
                            : " · nothing left open");

            publisher.publish(NotificationEvent.builder()
                    .userId(userId)
                    .templateName(NotificationTemplateName.RETRY_COMPLETED)
                    .channels(Set.of(NotificationChannel.IN_APP))
                    .title("Retry finished on " + (profileName == null ? "run " + runId : profileName))
                    .customInAppBody(body)
                    .projectId(projectId)
                    .runId(runId)
                    .build());
        } catch (RuntimeException e) {
            log.warn("Could not publish a retry notification for run {}: {}", runId, e.getMessage());
        }
    }

    private void completed(MigrationRun run) {
        String body = count(run.getSuccessRows()) + " rows written"
                + (run.getFailedRows() > 0 ? ", " + count(run.getFailedRows()) + " failed" : "")
                + (run.getSkippedRows() > 0 ? ", " + count(run.getSkippedRows()) + " skipped" : "")
                + " · " + describeTarget(run);

        // Completed-with-failures is still COMPLETED on the run row, and the title says so rather
        // than reading as an unqualified success. Somebody who only sees the headline should not
        // come away believing everything landed.
        String title = run.getFailedRows() > 0
                ? name(run) + " finished with " + count(run.getFailedRows()) + " failed rows"
                : name(run) + " completed";

        publish(run.getCreatedBy(), NotificationTemplateName.MIGRATION_COMPLETED, title, body, run);
    }

    private void failed(MigrationRun run) {
        String body = (run.getErrorMessage() == null || run.getErrorMessage().isBlank()
                ? "The run stopped before it finished."
                : run.getErrorMessage())
                + " · " + count(run.getSuccessRows()) + " rows had already been written";

        String title = name(run) + " failed"
                + (run.isDestinationProduction() ? " on production" : "");

        for (Long userId : recipientsFor(run)) {
            publish(userId, NotificationTemplateName.MIGRATION_FAILED, title, body, run);
        }
    }

    private Set<Long> recipientsFor(MigrationRun run) {
        Set<Long> recipients = new LinkedHashSet<>();
        if (run.getCreatedBy() != null) {
            recipients.add(run.getCreatedBy());
        }
        List<Long> interested = projectRepository.findInterestedUserIds(run.getProjectId());
        if (interested != null) {
            interested.stream().filter(Objects::nonNull).forEach(recipients::add);
        }
        return recipients;
    }

    private void publish(Long userId, NotificationTemplateName template, String title, String body,
                         MigrationRun run) {
        if (userId == null) {
            // A run started by a process rather than a person - nothing to notify.
            return;
        }
        publisher.publish(NotificationEvent.builder()
                .userId(userId)
                .templateName(template)
                .channels(Set.of(NotificationChannel.IN_APP))
                .title(title)
                .customInAppBody(body)
                .projectId(run.getProjectId())
                .runId(run.getId())
                .build());
    }

    /** The profile's name, or the run's id when the snapshot has none. */
    private String name(MigrationRun run) {
        return run.getProfileName() == null || run.getProfileName().isBlank()
                ? "Run " + run.getId()
                : run.getProfileName();
    }

    /** "Staging → Live", or as much of it as the run's snapshot recorded. */
    private String describeTarget(MigrationRun run) {
        String source = run.getSourceEnvironmentName() == null
                ? run.getSourceConnectionName() : run.getSourceEnvironmentName();
        String destination = run.getDestinationEnvironmentName() == null
                ? run.getDestinationConnectionName() : run.getDestinationEnvironmentName();
        if (source == null && destination == null) {
            return "No source or destination recorded";
        }
        return (source == null ? "?" : source) + " → " + (destination == null ? "?" : destination);
    }

    private String count(long value) {
        return String.format("%,d", value);
    }

    private void swallow(MigrationRun run, RuntimeException e) {
        log.warn("Could not publish a notification for run {}: {}", run.getId(), e.getMessage());
    }
}
