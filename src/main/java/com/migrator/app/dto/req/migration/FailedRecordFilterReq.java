package com.migrator.app.dto.req.migration;

import com.migrator.app.enums.migration.FailedRecordStatus;
import com.migrator.app.enums.migration.FailureKind;
import com.migrator.app.enums.migration.MigrationErrorCategory;
import lombok.Getter;
import lombok.Setter;

/**
 * How a run's failed-record queue is narrowed (Project_Requirement.md §16).
 *
 * <p>Every filter is nullable and null means "all". The search runs over the source reference and
 * the error message, which are the two things a person has in hand when they come looking: an id
 * from a spreadsheet, or the wording of an error they have seen before.</p>
 */
@Getter
@Setter
public class FailedRecordFilterReq extends com.migrator.app.core.dto.req.SearchFilter {

    /** null = open, resolved and discarded together. */
    private FailedRecordStatus status;

    /** null = both kinds; DEPENDENCY alone is how someone finds what a parent is holding up. */
    private FailureKind failureKind;

    private MigrationErrorCategory errorCategory;

    private String destinationTable;
}
