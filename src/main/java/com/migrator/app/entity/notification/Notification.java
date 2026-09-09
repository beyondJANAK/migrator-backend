package com.migrator.app.entity.notification;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.core.enums.NotificationSeverity;
import com.migrator.app.core.enums.NotificationTemplateName;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@Entity
@Table(name = "notifications",
        indexes = {
                // The two reads that exist: this user's list, newest first, and this user's unread
                // count. Both start with user_id, so one index shaped for the list serves the count.
                @Index(name = "idx_notification_user", columnList = "user_id, id"),
                @Index(name = "idx_notification_user_unread", columnList = "user_id, read_at")
        })
@AllArgsConstructor
@NoArgsConstructor
public class Notification extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "notification_seq_gen", sequenceName = "notification_seq", allocationSize = 50)
    @GeneratedValue(generator = "notification_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "template_name", nullable = false, length = 40)
    private NotificationTemplateName templateName;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, length = 10)
    private NotificationSeverity severity;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "body", columnDefinition = "text")
    private String body;

    /** What it is about. Nullable, so a future notification that is about nothing still fits. */
    @Column(name = "project_id")
    private Long projectId;

    @Column(name = "run_id")
    private Long runId;

    /** When the user saw it. Null means unread — the state the bell counts. */
    @Column(name = "read_at")
    private LocalDateTime readAt;
}
