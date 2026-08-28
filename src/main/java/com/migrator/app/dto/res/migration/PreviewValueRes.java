package com.migrator.app.dto.res.migration;

import com.migrator.app.enums.migration.MigrationErrorCategory;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One destination column of one previewed row: what was read, and what would be written. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PreviewValueRes {

    private String destinationColumn;

    /** The source column, joined source columns, or null for a value that reads no source. */
    private String sourceColumn;

    /** As read, before anything was done to it. */
    private String before;

    /** As it would be written. Null means a null would be written, which is not the same as blank. */
    private String after;

    /** True when the value changed on the way across - the screen leads the eye to these. */
    private boolean changed;

    /** Null when this value is fine. */
    private MigrationErrorCategory errorCategory;

    private String error;
}
