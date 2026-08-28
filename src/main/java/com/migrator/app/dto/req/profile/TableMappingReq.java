package com.migrator.app.dto.req.profile;

import com.migrator.app.enums.profile.DuplicateAction;
import com.migrator.app.enums.profile.KeyStrategy;
import com.migrator.app.enums.profile.WriteMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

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

    /**
     * A numeric source column whose total is compared across both databases after a run
     * (platform review §41). Optional — a checksum is only meaningful over a value carried across
     * unchanged, so most tables leave it empty.
     */
    @Size(max = 128)
    private String reconcileChecksumColumn;

    // --- cross-table identity (docs/RELATIONSHIPS.md §2, §5, §7) ------------------------------

    /** What this mapping produces in data terms - {@code customer}. Optional. */
    @Size(max = 100)
    private String logicalEntity;

    /** The source columns identifying one instance of it, comma-separated. */
    @Size(max = 500)
    private String sourceBusinessKey;

    /** Null means "whatever the profile's default says". */
    private KeyStrategy keyStrategy;

    /** Read only when {@link #keyStrategy} is FROM_SOURCE_COLUMN. */
    @Size(max = 128)
    private String keySourceColumn;

    /**
     * §5 - source tables joined into this one so a widening mapping composes its row in one read.
     * Whole-list like the mappings themselves: null and empty both mean "no joins", and anything
     * absent from the list is deleted.
     */
    @Valid
    private List<SourceJoinReq> sourceJoins;
}
