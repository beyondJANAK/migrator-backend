package com.migrator.app.dto.res.profile;

import com.migrator.app.enums.profile.DuplicateAction;
import com.migrator.app.enums.profile.KeyStrategy;
import com.migrator.app.enums.profile.WriteMode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TableMappingRes {

    private Long id;

    private Long profileId;

    private String sourceSchema;

    private String sourceTable;

    private String destinationSchema;

    private String destinationTable;

    private boolean included;

    private int executionOrder;

    private long columnCount;

    private long includedColumnCount;

    private WriteMode writeMode;

    private String keyColumns;

    private DuplicateAction duplicateAction;

    private boolean resetSequence;

    private boolean detectDuplicateRows;

    private boolean validateForeignKeys;

    private String reconcileChecksumColumn;

    private String logicalEntity;

    private String sourceBusinessKey;

    /** Narrows which source rows this mapping reads. Null reads every row. */
    private String filterCondition;

    /** Null when the mapping takes the profile's default; {@link #effectiveKeyStrategy} resolves it. */
    private KeyStrategy keyStrategy;

    /**
     * What this mapping will actually do, with the profile's default already applied - so the
     * screen and the engine read the same answer rather than each re-deriving the fallback.
     */
    private KeyStrategy effectiveKeyStrategy;

    private String keySourceColumn;

    private List<SourceJoinRes> sourceJoins;
}
