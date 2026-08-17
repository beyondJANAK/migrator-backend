package com.migrator.app.dto.req.profile;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * The profile's complete table mapping, saved in one request.
 *
 * <p>Whole-list rather than row-at-a-time on purpose: the mapping is one decision about which
 * tables the profile covers, and a screen that reorders rows and drops two of them would otherwise
 * have to issue an unordered mix of creates, updates and deletes and hope none of them failed
 * halfway. Rows carrying an id are kept - along with their column mappings - rows without one are
 * created, and anything absent from the list is deleted.</p>
 */
@Getter
@Setter
public class TableMappingsReq {

    @NotNull
    @Valid
    private List<TableMappingReq> mappings;
}
