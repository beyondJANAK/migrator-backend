package com.migrator.app.dto.req.migration;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DryRunReq {

    @Min(1)
    @Max(5000)
    private int sampleSize = 200;
}
