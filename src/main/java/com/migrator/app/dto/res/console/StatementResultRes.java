package com.migrator.app.dto.res.console;

import com.migrator.app.enums.console.StatementKind;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

/**
 * The outcome of one statement. A script produces one of these per statement, in the order they
 * ran, so a partial failure reads correctly: the statements before the failure report their real
 * results, and the ones after it were never attempted.
 */
@Getter
@Builder
public class StatementResultRes {

    /** Position in the submitted script, so the editor can point at the statement that failed. */
    private int index;

    /** The statement itself, as the user wrote it. */
    private String sql;

    private StatementKind kind;

    /** Column names, in select order. Empty for a statement that returns no rows. */
    private List<String> columns;

    /** Postgres type names, aligned with {@link #columns} - the grid shows them under the header. */
    private List<String> columnTypes;

    /** The rows, each aligned with {@link #columns}. Values are already JSON-safe. */
    private List<List<Object>> rows;

    /** Rows returned for a read, rows affected for a write. Null when the statement failed. */
    private Integer rowCount;

    /** True when the row limit cut the result short, so the grid can say so rather than mislead. */
    private boolean truncated;

    private long elapsedMs;

    /** The database's own message when it refused. Null on success. */
    private String error;
}
