package com.migrator.app.dto.req.profile;

import com.migrator.app.enums.profile.SourceJoinType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * A second source table joined into a table mapping (docs/RELATIONSHIPS.md §5). Sent nested inside
 * its table mapping, for the same reason a lookup rule travels inside its column mapping: a join
 * saved separately could leave a mapping whose column mappings name an alias that does not exist.
 */
@Getter
@Setter
public class SourceJoinReq {

    private Long id;

    @NotNull
    private SourceJoinType joinType = SourceJoinType.LEFT;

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
