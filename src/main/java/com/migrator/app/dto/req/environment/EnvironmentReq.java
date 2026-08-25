package com.migrator.app.dto.req.environment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Create/update one environment. {@code id == null} means create; {@code code} is create-only. */
@Getter
@Setter
public class EnvironmentReq {

    private Long id;

    /**
     * Upper-case identifier, unique within the project (DEV, QA, UAT_2). Constrained rather than
     * free text because connections and exported migration profiles reference environments by code.
     */
    @NotBlank
    @Size(max = 60)
    @Pattern(regexp = "^[A-Z0-9_]+$", message = "Code may only contain A-Z, 0-9 and underscores.")
    private String code;

    @NotBlank
    @Size(max = 100)
    private String name;

    @Size(max = 500)
    private String description;

    /**
     * See {@code Environment.production}. An object rather than a primitive so that absent is
     * distinguishable from false: absent means "leave it as it is" on an update, and false on a
     * create. A client that does not know the field yet must not be able to un-mark production by
     * saving a name change.
     */
    private Boolean production;
}
