package com.migrator.app.dto.res.profile;

import com.migrator.app.enums.profile.SourceJoinType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A saved joined source (docs/RELATIONSHIPS.md §5), returned nested inside its table mapping. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class SourceJoinRes {

    private Long id;

    private SourceJoinType joinType;

    private String joinSchema;

    private String joinTable;

    private String alias;

    private String joinOn;

    private int executionOrder;
}
