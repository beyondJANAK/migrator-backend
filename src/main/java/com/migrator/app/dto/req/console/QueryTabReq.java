package com.migrator.app.dto.req.console;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Create or update one console tab - {@code id} absent means create. */
@Getter
@Setter
public class QueryTabReq {

    private Long id;

    /** The connection the tab is pointed at; null is allowed while the user has not picked one. */
    private Long connectionId;

    @NotBlank(message = "A tab name is required.")
    @Size(max = 100, message = "A tab name may be at most 100 characters.")
    private String title;

    /** No size limit: this is the user's work, and truncating it silently would be a bug. */
    private String content;

    private Integer displayOrder;
}
