package com.migrator.app.dto.res.console;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class QueryExecRes {

    /** True when the script was refused pending confirmation. Nothing ran. */
    private boolean confirmationRequired;

    /** Populated only alongside {@link #confirmationRequired}. */
    private List<StatementWarningRes> warnings;

    /** One entry per statement that ran, in order. */
    private List<StatementResultRes> results;

    /** False when a statement failed - the grid uses it to decide whether to open the error panel. */
    private boolean success;

    /** Wall-clock time for the whole script, including the statements that failed. */
    private long elapsedMs;
}
