package com.migrator.app.dto.res.migration;

import com.migrator.app.enums.migration.RecordEventType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** One entry in a failed record's history (Project_Requirement.md §16). */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RecordEventRes {

    private Long id;

    private RecordEventType eventType;

    private String detail;

    /** The corrected payload as it stood after this event, JSON. Null where nothing changed. */
    private String payload;

    private LocalDateTime occurredAt;

    /**
     * Who did it. Left as the stored name even when the account is since deactivated - history
     * says who did something, and that does not expire when they leave.
     */
    private String actorName;
}
