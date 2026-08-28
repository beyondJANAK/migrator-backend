package com.migrator.app.dto.req.migration;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;

/** Options for the mapping preview (platform review §26). */
@Getter
@Setter
public class MappingPreviewReq {

    /** Rows to show. Small: this is read while editing a mapping, on every change. */
    @Min(1)
    @Max(50)
    private int rows = 10;
}
