package com.migrator.app.dto.req.profile;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class TableMappingsReq {

    @NotNull
    @Valid
    private List<TableMappingReq> mappings;
}
