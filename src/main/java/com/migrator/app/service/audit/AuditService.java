package com.migrator.app.service.audit;

import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.req.SearchFilter;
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

@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditMapper auditMapper;
    private final String className = this.getClass().getName();

    public PaginatedRes<AuditLogRes> list(AuditFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return PaginatedResHandler.getPaginatedData(
                auditMapper.getAuditLogs(
                        req.getTableName(), upper(req.getAction()), req.getActionBy(), req.getReferenceId(),
                        req.getFromDate(), req.getToDate(), req.getSearchValue(), req.getPagination()
                )
        );
    }

    public AuditLogDetailRes detail(Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        AuditLogRes entry = auditMapper.getAuditLog(id)
                .orElseThrow(() -> new ResourceNotFoundException("No audit entry with id " + id + "."));
        return new AuditLogDetailRes(entry, auditMapper.getFieldChanges(id), auditMapper.getSnapshot(id));
    }

    /** The tables that appear in the trail — read from the data, not from a list of constants. */
    public List<AuditOptionRes> auditedTables() {
        return auditMapper.getAuditedTables();
    }

    /** Everybody who appears in the audit log, busiest first. */
    public PaginatedRes<AuditOptionRes> actors(SearchFilter req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return PaginatedResHandler.getPaginatedData(auditMapper.getActors(req.getSearchValue(), req.getPagination()));
    }

    private String upper(String value) {
        return value == null ? "" : value.strip().toUpperCase(Locale.ROOT);
    }
}
