package com.migrator.app.dto.req.profile;

import com.migrator.app.core.annotation.ValidEnum;
import com.migrator.app.enums.profile.KeyStrategy;
import com.migrator.app.enums.profile.SourceKind;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ProfileReq {

    private Long id;

    @NotBlank
    @Size(max = 60)
    @Pattern(regexp = "^[A-Z0-9_]+$", message = "Code may only contain A-Z, 0-9 and underscores.")
    private String code;

    @NotBlank
    @Size(max = 100)
    private String name;

    @Size(max = 500)
    private String description;

    @NotNull(message = "Say what this profile reads from.")
    @ValidEnum(enumClass = SourceKind.class)
    private String sourceKind = "DATABASE";

    /** Required when {@link #sourceKind} is DATABASE; ignored and cleared otherwise. */
    private Long sourceConnectionId;

    /** Required when {@link #sourceKind} is EXCEL; ignored and cleared otherwise. */
    private Long excelSourceId;

    @NotNull
    private Long destinationConnectionId;

    @NotNull
    @ValidEnum(enumClass = KeyStrategy.class)
    private String keyStrategy = "DESTINATION_GENERATED";

    /** Null means "whatever suits the destination", which is on for a production one. */
    private Boolean approvalRequired;

    /** Rows per batch. The ceiling is a memory guard - a batch is held in memory before it is written. */
    @Min(1)
    @Max(50000)
    private int batchSize = 1000;

    @Min(0)
    @Max(10)
    private int maxRetries = 0;

    @Min(0)
    @Max(3600)
    private int retryDelaySeconds = 5;
}
