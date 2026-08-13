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

    private Integer maxLength;

    private int ordinalPosition;
}
