package com.migrator.app.dto.req.migration;

import jakarta.validation.constraints.NotEmpty;
import lombok.Getter;
import lombok.Setter;

import java.util.Map;

/**
 * A correction to one failed record (Project_Requirement.md §16).
 *
 * <p>The values are <b>source</b> columns, not destination ones. Correcting the input and re-running
 * the whole mapping keeps every transformation, lookup and validation the engine would have applied;
 * letting someone hand-write the destination row would skip all of it and put an unchecked row in a
 * production table.</p>
 *
 * <p>A partial map: only the columns being changed need be sent, and they are merged over the stored
 * payload. Sending the whole row would mean a screen that failed to render one field could silently
 * erase it.</p>
 *
 * <p><b>Nothing here is ever written to the source database.</b> The source is read-only to this
 * platform in every flow; a correction lives on the failed record.</p>
 */
@Getter
@Setter
public class CorrectRecordReq {

    @NotEmpty(message = "At least one value must be corrected.")
    private Map<String, Object> values;

    /** Why, in the corrector's own words. Optional, and it goes into the history verbatim. */
    private String note;
}
