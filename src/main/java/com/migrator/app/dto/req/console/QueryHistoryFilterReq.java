package com.migrator.app.dto.req.console;

import com.migrator.app.core.dto.req.SearchFilter;
import lombok.Getter;
import lombok.Setter;

/** List filter for the console's history panel. */
@Getter
@Setter
public class QueryHistoryFilterReq extends SearchFilter {

    /** null = every connection in the project the caller may reach. */
    private Long connectionId;

    /** True to show only the statements the database refused - the usual reason to open history. */
    private boolean failedOnly;
}
