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
    private Long userId;
    private String recipientEmail;
    private String recipientName;
    private NotificationTemplateName templateName;
    private Set<NotificationChannel> channels;
    private Map<String, String> variables;
    private String customInAppBody;
}
