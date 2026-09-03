package com.migrator.app.core.messaging;

import com.migrator.app.core.enums.NotificationChannel;
import com.migrator.app.core.enums.NotificationTemplateName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Map;
import java.util.Set;

/**
 * Something happened that a user asked to be told about (Project_Requirement.md §21).
 *
 * <p>One event per recipient, not one event with a list of them. A notification is read, dismissed
 * and acted on by one person, so fanning out at publish time keeps every later stage - the listener,
 * the row, the unread count - about a single user. A recipient list here would only have to be
 * unrolled downstream, in whichever listener remembered to.</p>
 *
 * <h3>What it deliberately does not carry</h3>
 * <p><b>No link.</b> {@code projectId} and {@code runId} say what the event is about, and the
 * frontend turns that into a route. A URL built here would be this application storing the other
 * application's routing table, in rows that outlive any reorganisation of it - so a screen renamed
 * next year would break every notification written before the rename.</p>
 *
 * <p><b>No severity.</b> It travels with {@link NotificationTemplateName}, because there is one
 * correct answer per event type; letting each publisher choose is how a failure eventually gets
 * published as INFO by whichever call site was written last.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class NotificationEvent {

    /** Who is being told. Exactly one person - see the class note. */
    private Long userId;

    private String recipientEmail;

    private String recipientName;

    private NotificationTemplateName templateName;

    /**
     * Where this should go.
     *
     * <p>Only {@code IN_APP} is delivered today - there is no mail sender configured in this
     * application. An {@code EMAIL} channel is <b>logged and skipped</b> rather than silently
     * dropped, because a notification nobody receives and nobody knows was not received is worse
     * than one that never claimed to exist.</p>
     */
    private Set<NotificationChannel> channels;

    /** Template variables, for the channels that render from a template rather than a stored body. */
    private Map<String, String> variables;

    /** The headline, already worded. Short enough to read in a dropdown without wrapping. */
    private String title;

    /** The line under it. Nullable: some events say everything in the title. */
    private String customInAppBody;

    /** What the event is about, so the reader can be taken there. */
    private Long projectId;

    private Long runId;
}
