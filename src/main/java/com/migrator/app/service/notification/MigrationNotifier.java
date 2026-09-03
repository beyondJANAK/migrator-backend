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
import java.util.Set;

/**
 * The four migration events users are told about (Project_Requirement.md §21).
 *
 * <p>One class that knows the wording, so the engine stays about migrating. The orchestrator calls
 * three lines; everything about who hears, how it is phrased and what happens if the bell is broken
 * is here.</p>
 *
 * <h3>Who hears what</h3>
 * <p>Started and completed go to <b>the person who started it</b>, and only them. They asked for the
 * run; nobody else needs a copy of "it began" and a project of six people does not want six inboxes
 * carrying every routine success.</p>
 *
 * <p>A <b>failure goes to the whole project</b> — its creator and every active member. A failed
 * migration is not a personal matter: the destination is in a state somebody has to look at, and the
 * one person who started it may well be the one person not at their desk. This is the only event
 * that fans out, which is what keeps the fan-out meaningful.</p>
 *
 * <p><b>Paused and cancelled produce nothing.</b> Both are things the user just did, on the screen
 * they are looking at, and a notification confirming an action back to the person who performed it a
 * second earlier is noise that teaches people to ignore the bell.</p>
 *
 * <h3>Nothing here can break a migration</h3>
 * <p>Every method catches. These are called from the engine, mid-run, and a run that finished
 * successfully must never be recorded as failed because the notification fan-out could not read the
 * project's members. The run's own rows are the record; this is a courtesy on top of them.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MigrationNotifier {

    private final NotificationPublisher publisher;
    private final ProjectRepository projectRepository;

    /** §21 "Migration Started". */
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

    /**
     * §21 "Migration Completed" and "Migration Failed" — whichever this run turned out to be.
     *
     * <p>One method for both because there is one moment: the engine settles a run once, and asking
     * it to choose which notification to send would put the wording decision back in the engine.</p>
     */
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

    /** §21 "Retry Completed" — to whoever asked for the retry, who is standing on the screen. */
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

    // --- internals -------------------------------------------------------------------------------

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

    /**
     * The project, plus the person who started the run.
     *
     * <p>The starter is added explicitly rather than assumed to be a member: an administrator can
     * start a run in a project they are not enrolled in, and the one person guaranteed to want the
     * failure is the one who caused it.</p>
     */
    private Set<Long> recipientsFor(MigrationRun run) {
        Set<Long> recipients = new LinkedHashSet<>();
        if (run.getCreatedBy() != null) {
            recipients.add(run.getCreatedBy());
        }
        List<Long> interested = projectRepository.findInterestedUserIds(run.getProjectId());
        if (interested != null) {
            interested.stream().filter(java.util.Objects::nonNull).forEach(recipients::add);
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
