package com.migrator.app.dto.res.migration;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * What an uploaded correction file did (Project_Requirement.md §16).
 *
 * <p>An import that only said "done" would be untrustworthy on a file of four thousand rows, where
 * the interesting number is always the one that did nothing. Every row is accounted for in exactly
 * one of these counts, and {@link #problems} names the first handful by row so the file can be
 * fixed rather than guessed at.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CorrectionImportRes {

    private int rowsRead;

    /** Rows whose values differed from what was stored, and which are now corrected. */
    private int corrected;

    /** Rows identical to what was already stored. Not an error - most of a file usually is. */
    private int unchanged;

    /** Rows whose id matched no record in this run. */
    private int notFound;

    /** Rows for records that are already resolved or discarded, which are left alone. */
    private int skipped;

    /** The first few problems, by sheet and row number. */
    private List<String> problems;

    /** Importing never retries. Corrections are reviewed, then retried deliberately. */
    @Builder.Default
    private boolean retried = false;
}
