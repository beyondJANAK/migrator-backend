package com.migrator.app.dto.req.project;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Save-or-update a project (id null = create) - Project_Requirement.md §2. */
@Getter
@Setter
public class ProjectReq {

    private Long id;

    /** Ignored on update; a project's code is fixed once anything references it. */
    @NotBlank
    @Size(min = 2, max = 60)
    @Pattern(regexp = "^[A-Z0-9_]+$", message = "must be uppercase letters, digits or underscores")
    private String code;

    @NotBlank
    @Size(max = 150)
    private String name;

    @Size(max = 500)
    private String description;

    /** Project setting: default rows per batch for migrations run here. */
    @Min(1)
    @Max(100000)
    private int batchSize = 1000;

    /** Project setting: abort a run on the first failed row instead of recording and continuing. */
    private boolean stopOnError = false;
}
