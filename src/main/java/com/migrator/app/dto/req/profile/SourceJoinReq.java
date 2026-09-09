package com.migrator.app.dto.req.profile;

import com.migrator.app.core.annotation.ValidEnum;
import com.migrator.app.enums.profile.SourceJoinType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SourceJoinReq {

    private Long id;

    @NotNull
    @ValidEnum(enumClass = SourceJoinType.class)
    private String joinType = "LEFT";

    @Size(max = 128)
    private String joinSchema;

    @NotBlank
    @Size(max = 128)
    private String joinTable;

    /** How column mappings name this table's columns: {@code alias.column}. */
    @NotBlank
    @Size(max = 60)
    private String alias;

    /** {@code baseColumn = joinColumn}, comma-separated for a composite join. */
    @NotBlank
    @Size(max = 1000)
    private String joinOn;
}
