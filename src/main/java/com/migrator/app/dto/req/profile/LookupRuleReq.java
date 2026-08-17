package com.migrator.app.dto.req.profile;

import com.migrator.app.enums.profile.LookupMissingAction;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** How a foreign key is resolved (Project_Requirement.md §11). Sent nested inside its column mapping. */
@Getter
@Setter
public class LookupRuleReq {

    private Long id;

    @Size(max = 128)
    private String lookupSchema;

    @NotBlank
    @Size(max = 128)
    private String lookupTable;

    /** §11 "Map by any unique column". */
    @NotBlank
    @Size(max = 128)
    private String matchColumn;

    /** §11 "Return primary key". */
    @NotBlank
    @Size(max = 128)
    private String returnColumn;

    @NotNull
    private LookupMissingAction onMissing = LookupMissingAction.FAIL_ROW;

    /** Read only when {@link #onMissing} is USE_DEFAULT. */
    private String defaultValue;

    private boolean cacheResults = true;
}
