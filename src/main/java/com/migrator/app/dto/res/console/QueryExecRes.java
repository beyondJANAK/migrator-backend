package com.migrator.app.dto.res.console;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

/**
 * The result of submitting a script - which is either a refusal to run it, or what happened.
 *
 * <p>When {@code confirmationRequired} is true nothing was executed and {@link #results} is empty;
 * {@link #warnings} says why. The client shows them, and resubmits with the confirmed flag if the
 * user still means it. Everything else is a normal run.</p>
 */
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
