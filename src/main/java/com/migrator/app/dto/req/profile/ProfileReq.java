package com.migrator.app.dto.req.profile;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * Create/update a migration profile's header (Project_Requirement.md §5). {@code id == null} means
 * create; {@code code} is create-only, since it is what a profile is referred to by.
 *
 * <p>The connections may be changed on an existing profile, but the service clears the mappings
 * when they are - a mapping is written against particular tables and columns, and silently keeping
 * it against a different database would produce a profile that looks configured and is not.</p>
 */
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

    @NotNull
    private Long sourceConnectionId;

    @NotNull
    private Long destinationConnectionId;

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
