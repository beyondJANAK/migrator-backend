package com.migrator.app.dto.req.profile;

import com.migrator.app.enums.profile.ColumnMappingType;
import com.migrator.app.enums.profile.ResolvePhase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * How one destination column is filled (Project_Requirement.md §9).
 *
 * <p>Only the fields the chosen {@link #mappingType} needs are validated - by the service, which
 * can see the type, rather than by annotations, which cannot. The rest are still stored, so
 * switching type to try something and switching back does not discard the previous setup.</p>
 */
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
    private ColumnMappingType mappingType = ColumnMappingType.DIRECT;

    /** False = §9 "Skip Columns". */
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

    /** §9 "Default Values" / "Null handling" - used whenever the computed value comes out null. */
    private String defaultValue;

    private boolean blankAsNull;

    private boolean destinationNullable = true;

    private boolean destinationPrimaryKey;

    private int ordinalPosition;

    /**
     * §4 - DEFERRED leaves the column null on insert and fills it in a second pass, which is the
     * only way a cycle gets written. Refused on a column the destination will not accept a null
     * in, since the first pass would fail on every row.
     */
    @NotNull
    private ResolvePhase resolvePhase = ResolvePhase.IMMEDIATE;

    // --- rules, saved with the mapping rather than through endpoints of their own -------------

    /**
     * §11 - required when {@link #mappingType} is LOOKUP, ignored otherwise. Nested here because
     * the column grid is edited and saved as one unit; a separate endpoint would mean a column
     * could be saved as a lookup with no rule to resolve it, which is a profile that cannot run.
     */
    @Valid
    private LookupRuleReq lookup;

    /** §12 - the pipeline, in the order it runs. Null and empty both mean "no transformations". */
    @Valid
    private List<TransformationReq> transformations;

    /** §13 - checks applied to the transformed value. */
    @Valid
    private List<ValidationRuleReq> validations;
}
