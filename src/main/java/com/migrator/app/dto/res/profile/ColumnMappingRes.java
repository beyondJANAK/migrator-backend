package com.migrator.app.dto.res.profile;

import com.migrator.app.enums.profile.ColumnMappingType;
import com.migrator.app.enums.profile.ResolvePhase;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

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

    private ResolvePhase resolvePhase;

    private LookupRuleRes lookup;

    private List<TransformationRes> transformations;

    private List<ValidationRuleRes> validations;
}
