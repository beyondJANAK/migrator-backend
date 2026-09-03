package com.migrator.app.dto.req.audit;

import com.migrator.app.core.dto.req.SearchFilter;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/**
 * The audit trail's filters (Project_Requirement.md §23).
 *
 * <p>Five, and every one of them is a way of narrowing a question somebody actually arrives with:
 * "what did this person do", "what happened to this record", "what changed last Tuesday", "show me
 * the deletions", "show me the failed logins".</p>
 */
@Getter
@Setter
public class AuditFilterReq extends SearchFilter {

    /** One audited table, by its database name — the filter list is built from the data. */
    private String tableName;

    private String action;

    /** A user id, as stored. The literal {@code SYSTEM} is a valid value here. */
    private String actionBy;

    /**
     * One record's whole history, when paired with {@link #tableName}.
     *
     * <p>Alone it is nearly useless — id 7 exists in every table — so the query requires the table
     * beside it rather than silently returning a mixture.</p>
     */
    private String referenceId;

    private LocalDate fromDate;

    private LocalDate toDate;
}
