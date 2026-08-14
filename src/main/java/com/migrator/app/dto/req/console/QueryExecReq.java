package com.migrator.app.dto.req.console;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/** A script to run against one connection. */
@Getter
@Setter
public class QueryExecReq {

    @NotNull(message = "A connection is required.")
    private Long connectionId;

    /**
     * The SQL to run. Usually not the whole editor: the console sends the selection, or the single
     * statement the cursor is in, which is what Ctrl+Enter means in every other client.
     */
    @NotBlank(message = "There is nothing to run.")
    private String sql;

    /**
     * How many rows a read may return before the result is marked truncated. A console must never
     * be able to pull a hundred-million-row table into a browser tab by accident, so this is
     * clamped server-side and defaulted when absent.
     */
    private Integer maxRows;

    /**
     * The user has seen the warnings and wants to proceed anyway.
     *
     * <p>False on the first attempt, always. An UPDATE with no WHERE comes back as a refusal
     * carrying the list of what it would do, and only a second, deliberate request runs it. The
     * editor draws its own warnings, but this flag is what actually gates execution - a check that
     * lives only in the client is a check that a client can skip.</p>
     */
    private boolean confirmed;
}
