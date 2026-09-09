package com.migrator.app.dto.res.console;

import com.migrator.app.enums.console.StatementKind;
import lombok.Builder;
import lombok.Getter;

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
