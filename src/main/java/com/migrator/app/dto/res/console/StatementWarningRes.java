package com.migrator.app.dto.res.console;

import com.migrator.app.enums.console.StatementKind;
import lombok.Builder;
import lombok.Getter;

/**
 * One reason the console stopped before running a script.
 *
 * <p>The warning names the statement and says plainly what it would do, because "are you sure?" on
 * its own is a prompt people learn to click through. "This DELETE has no WHERE clause and will
 * remove every row in the table" is a prompt they read.</p>
 */
@Getter
@Builder
public class StatementWarningRes {

    /** Position in the submitted script - the editor highlights this statement. */
    private int index;

    private StatementKind kind;

    /** A one-line form of the statement, for the dialog. */
    private String preview;

    /** What will happen, in plain words. */
    private String message;
}
