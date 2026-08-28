package com.migrator.app.dto.res.migration;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * A handful of real rows put through one table mapping (platform review §26).
 *
 * <p>The gap this closes: the wizard maps columns and never shows what a value <i>becomes</i>. A
 * trim, a date format and a lookup chained together are easy to get wrong and impossible to check
 * by reading the configuration, and the alternative to seeing it here is finding out during a
 * migration.</p>
 *
 * <p>Served by the same code that the dry run uses, deliberately. Two implementations of "what
 * happens to this value" would agree right up until the day they did not, and that day would be
 * the one where the preview said fine and the run said otherwise.</p>
 */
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
