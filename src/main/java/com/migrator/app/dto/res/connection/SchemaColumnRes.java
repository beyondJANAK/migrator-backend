package com.migrator.app.dto.res.connection;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One column of a table in a connected database (feeds column mapping in slice 5). */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class SchemaColumnRes {

    private String columnName;

    private String dataType;

    private boolean nullable;

    private boolean primaryKey;

    /** Present only for a foreign key, as {@code schema.table.column}. */
    private String referencesColumn;

    /**
     * True for a column the destination computes for itself - {@code GENERATED ALWAYS AS}, or an
     * identity column declared ALWAYS. Writing to one fails on every row, so preflight refuses a
     * mapping that fills it rather than letting the run discover it.
     */
    private boolean generated;

    private Integer maxLength;

    private int ordinalPosition;
}
