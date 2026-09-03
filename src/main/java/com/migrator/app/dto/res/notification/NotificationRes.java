package com.migrator.app.dto.res.notification;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * One notification, as the bell and the list render it (Project_Requirement.md §21).
 *
 * <p>The words come from the stored row rather than being rebuilt from the run, so a notification
 * keeps saying what was true when it was written after the profile is renamed and the run archived.
 * {@code projectId} and {@code runId} are navigation only — the frontend turns them into a route,
 * because a URL stored in these rows would be this application keeping the other one's routing
 * table in data that outlives any reorganisation of it.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class NotificationRes {

    private Long id;

    /** The event type, so the client can pick an icon without parsing the words. */
    private String templateName;

    private String severity;

    private String title;

    private String body;

    private Long projectId;

    private String projectName;

    private Long runId;

    private LocalDateTime createdDate;

    /** Null while unread. A timestamp rather than a flag — when they saw it is the useful half. */
    private LocalDateTime readAt;
}
