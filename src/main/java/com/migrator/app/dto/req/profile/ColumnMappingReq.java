package com.migrator.app.dto.req.profile;

import com.migrator.app.core.annotation.ValidEnum;
import com.migrator.app.enums.profile.ColumnMappingType;
import com.migrator.app.enums.profile.ResolvePhase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class ColumnMappingReq {

    private Long id;

    @NotBlank
    @Size(max = 128)
    private String destinationColumn;

    @Size(max = 64)
    private String destinationDataType;

    /** Required for DIRECT and SPLIT; ignored by the others. */
    @Size(max = 128)
    private String sourceColumn;

    @Size(max = 64)
    private String sourceDataType;

    @NotNull
    @ValidEnum(enumClass = ColumnMappingType.class)
    private String mappingType = "DIRECT";

    private boolean included = true;

    private String constantValue;

    /** MERGE: comma-separated source columns, in the order they are joined. */
    @Size(max = 1000)
    private String sourceColumns;

    @Size(max = 20)
    private String separator;

    /** SPLIT: zero-based part to take. */
    private Integer splitIndex;

    private String expression;

    private String defaultValue;

    private boolean blankAsNull;

    private boolean destinationNullable = true;

    private boolean destinationPrimaryKey;

    private int ordinalPosition;

    @NotNull
    @ValidEnum(enumClass = ResolvePhase.class)
    private String resolvePhase = "IMMEDIATE";

    @Valid
    private LookupRuleReq lookup;

    @Valid
    private List<TransformationReq> transformations;

    @Valid
    private List<ValidationRuleReq> validations;
}
