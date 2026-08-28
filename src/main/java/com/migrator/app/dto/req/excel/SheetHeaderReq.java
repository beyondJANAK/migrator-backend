package com.migrator.app.dto.req.excel;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;

/**
 * Re-reads a sheet with the header on a different row (Project_Requirement.md §7).
 *
 * <p>Bounded well below anything a real header could be at. A header row of fifty thousand would
 * make the parser walk the file to find nothing, and the number comes from a request body.</p>
 */
@Getter
@Setter
public class SheetHeaderReq {

    @Min(value = 0, message = "The header row cannot be negative.")
    @Max(value = 200, message = "The header row must be within the first 200 rows.")
    private int headerRow;

    /** How many data rows the preview returns. */
    @Min(1)
    @Max(200)
    private int rows = 20;
}
