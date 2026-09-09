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
public class ColumnMappingSuggestionRes {

    private String destinationColumn;

    private String destinationDataType;

    private boolean destinationNullable;

    private boolean destinationPrimaryKey;

    private int ordinalPosition;

    /** Null when no source column resembled this one closely enough to propose. */
    private String sourceColumn;

    private String sourceDataType;

    /** 0-100, on the same scale as the table suggestion's. */
    private int confidence;

    /** False when the two types are in different families - surfaced, never enforced. */
    private boolean typeCompatible;

    /** True when this destination column already has a saved mapping. */
    private boolean alreadyMapped;
}
