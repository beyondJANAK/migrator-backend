package com.migrator.app.dto.req.profile;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * One table mapping's complete column mapping, saved in one request - same whole-list contract as
 * {@link TableMappingsReq}, and for the same reason: the column grid is edited as a unit.
 */
@Getter
@Setter
public class ColumnMappingsReq {

    @NotNull
    @Valid
    private List<ColumnMappingReq> mappings;
}
