package com.migrator.app.service.audit;

import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.res.PaginatedRes;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.handler.PaginatedResHandler;
import com.migrator.app.dto.req.audit.AuditFilterReq;
import com.migrator.app.dto.res.audit.AuditLogDetailRes;
import com.migrator.app.dto.res.audit.AuditLogRes;
import com.migrator.app.dto.res.audit.AuditOptionRes;
import com.migrator.app.mapper.audit.AuditMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/**
 * Reading the audit trail (Project_Requirement.md §23).
 *
 * <p>Read-only, and that is structural rather than a decision anybody has to keep making.
 * {@code audit_logs} is immutable by database trigger, has no JPA entity and no repository, and the
 * single application write in the system is {@link AuditWriter}'s sign-in insert. There is nothing
 * in this class that could edit history even by mistake.</p>
 *
 * <h3>What it does not cover, and where that lives instead</h3>
 * <p>§23 lists seven things to track. Five are row changes and the triggers record them. Sign-ins
 * are written by {@link AuditWriter}. The remaining two — migration executions and retry operations
 * — are deliberately <b>not</b> copied in here, because they are already recorded properly
 * elsewhere: a run is {@code migration_runs} and its tables, read on the History screen; a retry is
 * {@code migration_record_events}, slice 9's append-only per-record history. Duplicating either into
 * this table would mean an audit row per batch of a migration — hundreds of thousands of them saying
 * "the counter went up" — which is a progress bar written down twice, not a trail.</p>
 *
 * <p>Runs still appear here on creation and deletion, through the lifecycle-only trigger in
 * {@code database/Slice15_AuditTrail.sql}: somebody started a migration, and somebody removed one,
 * are audit facts. What the migration then did is History's answer.</p>
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditMapper auditMapper;
    private final String className = this.getClass().getName();

    public PaginatedRes<AuditLogRes> list(AuditFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return PaginatedResHandler.getPaginatedData(auditMapper.getAuditLogs(
                blank(req.getTableName()),
                upper(req.getAction()),
                blank(req.getActionBy()),
                blank(req.getReferenceId()),
                req.getFromDate(),
                req.getToDate(),
                blank(req.getSearchValue()),
                req.getPagination()));
    }

    /**
     * One entry, with its values.
     *
     * <p>Three reads rather than one row with three columns: the header is small and always wanted,
     * the diff only exists on an update, and the snapshot is the expensive one. Fetching them
     * together would mean every detail view paid for the whole row of JSON even when the answer was
     * "two fields changed".</p>
     */
    public AuditLogDetailRes detail(Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        AuditLogRes entry = auditMapper.getAuditLog(id);
        if (entry == null) {
            throw new ResourceNotFoundException("No audit entry with id " + id + ".");
        }
        return AuditLogDetailRes.builder()
                .entry(entry)
                .changes(auditMapper.getFieldChanges(id))
                .snapshot(auditMapper.getSnapshot(id))
                .build();
    }

    /** The tables that appear in the trail — read from the data, not from a list of constants. */
    public List<AuditOptionRes> auditedTables() {
        return auditMapper.getAuditedTables();
    }

    /** Everybody who appears in it, busiest first. */
    public List<AuditOptionRes> actors() {
        return auditMapper.getActors();
    }

    // --- internals -------------------------------------------------------------------------------

    /**
     * Empty string rather than null, because that is what the SQL's filters test against.
     *
     * <p>Every predicate in the mapper is {@code (#{x} = '' or ...)}. A null would make the
     * comparison itself null, which is not true — so the clause would exclude every row rather than
     * matching all of them, and an unset filter would silently empty the screen.</p>
     */
    private String blank(String value) {
        return value == null ? "" : value.strip();
    }

    private String upper(String value) {
        return value == null ? "" : value.strip().toUpperCase(Locale.ROOT);
    }
}
