package com.migrator.app.dto.res.profile;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A proposed table pairing (Project_Requirement.md §8 "Auto Mapping", §25 smart features).
 *
 * <p>A suggestion is <b>not</b> saved. Auto-mapping guesses from names, and a guess that wrote
 * itself into the profile would be indistinguishable afterwards from a decision the user made -
 * which is exactly the distinction that matters when a migration writes to the wrong table. So the
 * server proposes, the screen shows the confidence, and only what comes back in a save request
 * becomes the profile.</p>
 */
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
