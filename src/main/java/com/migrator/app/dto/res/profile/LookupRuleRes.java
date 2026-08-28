package com.migrator.app.dto.res.profile;

import com.migrator.app.enums.profile.LookupMissingAction;
import com.migrator.app.enums.profile.ResolveVia;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A saved foreign-key lookup rule (§11), returned nested inside its column mapping. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class LookupRuleRes {

    private Long id;

    private ResolveVia resolveVia;

    private String sourceEntity;

    private String lookupSchema;

    private String lookupTable;

    private String matchColumn;

    private String returnColumn;

    private LookupMissingAction onMissing;

    private String defaultValue;

    private boolean cacheResults;
}
