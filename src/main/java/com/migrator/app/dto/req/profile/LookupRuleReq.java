package com.migrator.app.dto.req.profile;

import com.migrator.app.core.annotation.ValidEnum;
import com.migrator.app.enums.profile.LookupMissingAction;
import com.migrator.app.enums.profile.ResolveVia;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class LookupRuleReq {

    private Long id;

    /**
     * Which mechanism answers this. DESTINATION_QUERY needs the three columns below;
     * IDENTITY_MAP needs {@link #sourceEntity} instead and leaves them empty.
     */
    @NotNull
    @ValidEnum(enumClass = ResolveVia.class)
    private String resolveVia = "DESTINATION_QUERY";

    /** The {@code logicalEntity} to resolve against, for IDENTITY_MAP. */
    @Size(max = 100)
    private String sourceEntity;

    @Size(max = 128)
    private String lookupSchema;

    /** The destination table searched. Required by DESTINATION_QUERY only. */
    @Size(max = 128)
    private String lookupTable;

    @Size(max = 128)
    private String matchColumn;

    @Size(max = 128)
    private String returnColumn;

    @NotNull
    @ValidEnum(enumClass = LookupMissingAction.class)
    private String onMissing = "FAIL_ROW";

    /** Read only when {@link #onMissing} is USE_DEFAULT. */
    private String defaultValue;

    private boolean cacheResults = true;
}
