package com.migrator.app.dto.res.audit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AuditLogRes {

    private Long id;

    private String tableName;

    /** The id of the row that changed, as text — the column is text because not every key is a number. */
    private String referenceId;

    private String action;

    private String actionBy;

    private String actionByName;

    private OffsetDateTime actionDate;

    /** The client address the change came from, where the trigger could see one. */
    private String ipAddress;

    private String applicationName;

    /** How many fields an UPDATE touched. Zero for inserts, deletes and sign-ins. */
    private int changedCount;

    /** The changed field names, comma-separated — enough to scan a list without opening rows. */
    private String changedFields;
}
