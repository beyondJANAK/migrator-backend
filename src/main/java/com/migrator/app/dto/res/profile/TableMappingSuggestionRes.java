package com.migrator.app.dto.res.profile;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TableMappingSuggestionRes {

    private String sourceSchema;

    private String sourceTable;

    private long estimatedRows;

    /** Null when nothing in the destination resembled this table closely enough to propose. */
    private String destinationSchema;

    private String destinationTable;

    /** 0-100. 100 means the names matched exactly once normalized, not that the shapes agree. */
    private int confidence;

    /** True when this table already has a saved mapping, so the screen can leave it alone. */
    private boolean alreadyMapped;
}
