package com.migrator.app.dto.res.profile;

import com.migrator.app.enums.profile.ColumnMappingType;
import com.migrator.app.enums.profile.ResolvePhase;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/** One saved column mapping (Project_Requirement.md §9), mirroring the entity field for field. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ColumnMappingRes {

    private Long id;

    private Long tableMappingId;

    private String destinationColumn;

    private String destinationDataType;

    private String sourceColumn;

    private String sourceDataType;

    private ColumnMappingType mappingType;

    private boolean included;

    private String constantValue;

    private String sourceColumns;

    private String separator;

    private Integer splitIndex;

    private String expression;

    private String defaultValue;

    private boolean blankAsNull;

    private boolean destinationNullable;

    private boolean destinationPrimaryKey;

    private int ordinalPosition;

    /** §4 - whether this column is written with the row or by a second pass. */
    private ResolvePhase resolvePhase;

    /** §11 - present only for a LOOKUP mapping. */
    private LookupRuleRes lookup;

    /** §12 - the pipeline, in the order it runs. Never null; empty when there are none. */
    private List<TransformationRes> transformations;

    /** §13 - checks applied to the transformed value. Never null. */
    private List<ValidationRuleRes> validations;
}
