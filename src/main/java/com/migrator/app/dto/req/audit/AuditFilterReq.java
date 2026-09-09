package com.migrator.app.dto.req.audit;

import com.migrator.app.core.dto.req.SearchFilter;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

@Getter
@Setter
public class AuditFilterReq extends SearchFilter {

    /** One audited table, by its database name — the filter list is built from the data. */
    private String tableName;

    private String action;

    /** A user id, as stored. The literal {@code SYSTEM} is a valid value here. */
    private String actionBy;

    private String referenceId;

    private LocalDate fromDate;

    private LocalDate toDate;

    public String getReferenceId() {
        return referenceId != null ? referenceId.strip() : "";
    }

    public String getTableName() {
        return tableName != null ? tableName.strip() : "";
    }

    public String getActionBy() {
        return actionBy != null ? actionBy.strip() : "";
    }
}
