package com.migrator.app.dto.req.migration;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;

/** Options for a dry run (Project_Requirement.md §14). */
@Getter
@Setter
public class DryRunReq {

    /**
     * Rows read per table.
     *
     * <p>Bounded, and low by default. A dry run's value is finding the problems that repeat -
     * a column that is too long, a date nothing parses, a lookup that resolves for nobody - and
     * those show up in the first few hundred rows. Reading ten million to confirm it would turn a
     * check you run often into one you run once, and hold an HTTP request open while it happened.
     * The ceiling is what keeps that true regardless of what is asked for.</p>
     */
    @Min(1)
    @Max(5000)
    private int sampleSize = 200;
}
