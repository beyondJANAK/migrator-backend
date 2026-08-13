package com.migrator.app.dto.req.connection;

import com.migrator.app.core.dto.req.SearchFilter;
import lombok.Getter;
import lombok.Setter;

/** List filter for a project's connections. */
@Getter
@Setter
public class ConnectionFilterReq extends SearchFilter {

    /** null = every environment the caller may reach. */
    private Long environmentId;
}
