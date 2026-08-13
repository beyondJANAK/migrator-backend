package com.migrator.app.dto.res.connection;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One table discovered by introspecting a connection's schema (feeds table mapping in slice 5). */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class SchemaTableRes {

    private String schemaName;

    private String tableName;

    /** Postgres' planner estimate; exact enough to size a migration, and free to read. */
    private long estimatedRows;
}
