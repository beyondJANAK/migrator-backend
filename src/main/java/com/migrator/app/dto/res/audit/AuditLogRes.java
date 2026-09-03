package com.migrator.app.dto.res.audit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * One line of the audit trail (Project_Requirement.md §23).
 *
 * <p>Deliberately without the payloads. {@code row_data} and {@code new_data} are whole rows as
 * JSON, and a page of fifty of them is megabytes of text of which the screen renders none — the list
 * shows who did what to which record, and the detail endpoint is where the values are. A list that
 * carried them would make paging through a year of history cost the size of the database.</p>
 *
 * <p>{@code changedCount} is the exception, and it earns its place: "eleven fields changed" is what
 * decides whether a row is worth opening, and it is one integer rather than the object it counts.</p>
 */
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

    /**
     * The account behind the change, resolved to a name where one exists.
     *
     * <p>The stored column is a user id as text, or the literal {@code SYSTEM}. A deleted user still
     * resolves, because the join is not filtered on {@code is_active}: an audit trail that forgot
     * who someone was the moment their account was closed would lose exactly the entries anybody
     * goes looking for.</p>
     */
    private String actionBy;

    private String actionByName;

    /**
     * When it happened, with its offset.
     *
     * <p>{@code OffsetDateTime} rather than the {@code LocalDateTime} every other DTO here uses,
     * because {@code audit_logs.action_date} is the one {@code timestamptz} column in this database
     * — {@code database/AuditLog.sql} declared it that way, and every Hibernate-generated table is
     * {@code timestamp without time zone}. The Postgres driver refuses to hand a {@code timestamptz}
     * to a {@code LocalDateTime}, so the reflex choice is a runtime failure rather than a style
     * point.</p>
     *
     * <p>Keeping the offset is also the right answer for this table specifically. Casting the zone
     * away in SQL would reinterpret every historical row against whatever timezone the server
     * happens to be in — on the one screen whose entire value is being exact about when things
     * happened.</p>
     */
    private OffsetDateTime actionDate;

    /** The client address the change came from, where the trigger could see one. */
    private String ipAddress;

    private String applicationName;

    /** How many fields an UPDATE touched. Zero for inserts, deletes and sign-ins. */
    private int changedCount;

    /** The changed field names, comma-separated — enough to scan a list without opening rows. */
    private String changedFields;
}
