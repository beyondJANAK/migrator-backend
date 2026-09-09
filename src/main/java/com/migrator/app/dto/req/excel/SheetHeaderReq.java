package com.migrator.app.dto.req.excel;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;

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
