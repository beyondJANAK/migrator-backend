package com.migrator.app.dto.res.audit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * One audit entry with its values (Project_Requirement.md §23).
 *
 * <p>Its own request rather than a field on the list, because this is the expensive half: whole rows
 * as JSON, expanded into a diff. A reader opens one of these for every few hundred lines they scan
 * past, so making the list carry them would be paying that cost several hundred times over for one
 * use of it.</p>
 *
 * <p>Credentials are already gone by the time anything here reads them — {@code audit_redact()}
 * blanks any key that looks like a password or a token <em>before</em> the trigger writes the row,
 * so there is no secret in the table for this endpoint to leak. That is worth knowing when reading
 * this class: it is not being careful, the write side already was.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AuditLogDetailRes {

    private AuditLogRes entry;

    /**
     * The fields that changed, one row each.
     *
     * <p>Empty for an insert or a delete: nothing "changed" in either — the whole row arrived or the
     * whole row left, and {@link #snapshot} is what says so.</p>
     */
    private List<AuditFieldChangeRes> changes;

    /**
     * The row as it stood, as JSON.
     *
     * <p>The new row for an insert, the old one for a delete, and for an update the state
     * <em>before</em> it — since {@link #changes} already carries the after. Raw rather than
     * expanded, because for these two actions the interesting thing is the whole record, and a
     * table of forty single-value "changes" would be a worse rendering of it.</p>
     */
    private String snapshot;
}
