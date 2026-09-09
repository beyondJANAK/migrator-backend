package com.migrator.app.dto.req.project;

import com.migrator.app.core.dto.req.SearchFilter;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ProjectFilterReq extends SearchFilter {

    /** {@code ACTIVE} or {@code ARCHIVED}; blank/null returns both. */
    private String status;

    /** Never null - the SQL relies on {@code #{status} = '' or ...}. */
    public String getStatus() {
        return status != null ? status : "";
    }
}
