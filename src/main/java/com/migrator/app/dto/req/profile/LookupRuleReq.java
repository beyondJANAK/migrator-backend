package com.migrator.app.dto.req.profile;

import com.migrator.app.enums.profile.LookupMissingAction;
import com.migrator.app.enums.profile.ResolveVia;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** How a foreign key is resolved (Project_Requirement.md §11). Sent nested inside its column mapping. */
@Getter
@Setter
public class LookupRuleReq {

    private Long id;

    /**
     * Which mechanism answers this. DESTINATION_QUERY needs the three columns below;
     * IDENTITY_MAP needs {@link #sourceEntity} instead and leaves them empty.
     */
    @NotNull
    private ResolveVia resolveVia = ResolveVia.DESTINATION_QUERY;

    /** The {@code logicalEntity} to resolve against, for IDENTITY_MAP. */
    @Size(max = 100)
    private String sourceEntity;

    @Size(max = 128)
    private String lookupSchema;

    /** The destination table searched. Required by DESTINATION_QUERY only. */
    @Size(max = 128)
    private String lookupTable;

    /** §11 "Map by any unique column". */
    @Size(max = 128)
    private String matchColumn;

    /** §11 "Return primary key". */
    @Size(max = 128)
    private String returnColumn;

    @NotNull
    private LookupMissingAction onMissing = LookupMissingAction.FAIL_ROW;

    /** Read only when {@link #onMissing} is USE_DEFAULT. */
    private String defaultValue;

    private boolean cacheResults = true;
}
