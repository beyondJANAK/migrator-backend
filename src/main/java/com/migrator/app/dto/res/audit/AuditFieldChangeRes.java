package com.migrator.app.dto.res.audit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One field that changed, before and after (Project_Requirement.md §23).
 *
 * <p>Expanded in SQL rather than shipped as two JSON blobs for the browser to diff. Postgres already
 * holds both objects and can walk them in one pass; doing it here means the API answers the question
 * that was asked — <em>what changed</em> — instead of the raw material for it, and every client that
 * ever reads this endpoint gets the same diff rather than its own implementation of one.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AuditFieldChangeRes {

    private String field;

    /** Null on an insert — there was nothing there before. */
    private String oldValue;

    /** Null on a delete. */
    private String newValue;
}
