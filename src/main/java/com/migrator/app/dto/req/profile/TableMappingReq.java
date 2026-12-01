package com.migrator.app.dto.req.profile;

import com.migrator.app.core.annotation.ValidEnum;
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

    private boolean included = true;

    private int executionOrder;

    @NotNull
    @ValidEnum(enumClass = WriteMode.class)
    private String writeMode = "INSERT";

    /** Comma-separated destination columns. Required by UPDATE and UPSERT. */
    @Size(max = 500)
    private String keyColumns;

    @NotNull
    @ValidEnum(enumClass = DuplicateAction.class)
    private String duplicateAction = "FAIL";

    private boolean resetSequence;

    private boolean detectDuplicateRows;

    private boolean validateForeignKeys;

    @Size(max = 128)
    private String reconcileChecksumColumn;

    /** What this mapping produces in data terms - {@code customer}. Optional. */
    @Size(max = 100)
    private String logicalEntity;

    /** The source columns identifying one instance of it, comma-separated. */
    @Size(max = 500)
    private String sourceBusinessKey;

    /** A boolean SQL predicate narrowing the rows read - {@code user_type = 'SEEKER'}. */
    @Size(max = 1000)
    private String filterCondition;

    /** Null means "whatever the profile's default says". */
    @ValidEnum(enumClass = KeyStrategy.class, nullable = true)
    private String keyStrategy;

    /** Read only when {@link #keyStrategy} is FROM_SOURCE_COLUMN. */
    @Size(max = 128)
    private String keySourceColumn;

    @Valid
    private List<SourceJoinReq> sourceJoins;
}
