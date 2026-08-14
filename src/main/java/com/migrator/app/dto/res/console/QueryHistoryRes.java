package com.migrator.app.dto.res.console;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** One past statement. Mapped by MyBatis, so plain setters rather than a builder. */
@Getter
@Setter
public class QueryHistoryRes {

    private Long id;
    private Long connectionId;
    private String connectionName;
    private String statementSql;
    private String kind;
    private boolean succeeded;
    private Integer rowCount;
    private long elapsedMs;
    private String errorMessage;
    private LocalDateTime executedAt;
}
