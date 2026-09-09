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
