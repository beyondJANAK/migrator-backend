package com.migrator.app.dto.req.migration;

import jakarta.validation.constraints.NotEmpty;
import lombok.Getter;
import lombok.Setter;

import java.util.Map;

@Getter
@Setter
public class CorrectRecordReq {

    @NotEmpty(message = "At least one value must be corrected.")
    private Map<String, Object> values;

    /** Why, in the corrector's own words. Optional, and it goes into the history verbatim. */
    private String note;
}
