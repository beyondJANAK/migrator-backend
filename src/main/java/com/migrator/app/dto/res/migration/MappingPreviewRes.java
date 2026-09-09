package com.migrator.app.dto.res.migration;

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
public class MappingPreviewRes {

    private Long tableMappingId;

    private String sourceTable;

    private String destinationTable;

    /** The destination columns shown, in the order the destination declares them. */
    private List<String> columns;

    private List<PreviewRowRes> rows;

    /** How many of the previewed rows would fail - the number, not just the red cells. */
    private long invalidRows;

    /** Set when the source could not be read; the rows are then empty. */
    private String readError;
}
