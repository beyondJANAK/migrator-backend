package com.migrator.app.dto.res.notification;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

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
