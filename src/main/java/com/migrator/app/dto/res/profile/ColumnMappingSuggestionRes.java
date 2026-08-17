package com.migrator.app.dto.res.profile;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A proposed column pairing (Project_Requirement.md §9 "Auto Mapping", §25).
 *
 * <p>Keyed by the destination column and produced for <b>every</b> one of them, matched or not:
 * the point of the proposal is to show what the destination still needs, and a list that omitted
 * the unmatched columns would hide precisely the ones requiring a decision.</p>
 *
 * <p>{@link #typeCompatible} is a warning, not a veto. Postgres will happily take an integer into
 * a {@code text} column, and a {@code varchar} into a {@code date} sometimes works and sometimes
 * fails on row nine thousand - so a mismatch is surfaced and left to the user, and the dry run in
 * slice 7 is where it gets tested against real values.</p>
 */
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
