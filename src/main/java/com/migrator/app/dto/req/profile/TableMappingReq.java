package com.migrator.app.dto.req.profile;

import com.migrator.app.enums.profile.DuplicateAction;
import com.migrator.app.enums.profile.WriteMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** One source-table-to-destination-table pair (Project_Requirement.md §8). */
@Getter
@Setter
public class TableMappingReq {

    /** Null for a mapping being added; present to keep an existing one and its column work. */
    private Long id;

    @Size(max = 128)
    private String sourceSchema;

    @NotBlank
    @Size(max = 128)
    private String sourceTable;

    @Size(max = 128)
    private String destinationSchema;

    @NotBlank
    @Size(max = 128)
    private String destinationTable;

    /** False = §8 "Ignore Tables": kept, with its column mappings, but skipped by a run. */
    private boolean included = true;

    private int executionOrder;

    // --- primary key handling (§10) and table-scoped validation (§13) -------------------------

    @NotNull
    private WriteMode writeMode = WriteMode.INSERT;

    /** Comma-separated destination columns. Required by UPDATE and UPSERT. */
    @Size(max = 500)
    private String keyColumns;

    @NotNull
    private DuplicateAction duplicateAction = DuplicateAction.FAIL;

    private boolean resetSequence;

    private boolean detectDuplicateRows;

    private boolean validateForeignKeys;
}
