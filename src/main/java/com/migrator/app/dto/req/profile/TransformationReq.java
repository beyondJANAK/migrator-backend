package com.migrator.app.dto.req.profile;

import com.migrator.app.enums.profile.TransformationType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * One step in a column's transformation pipeline (§12). The list's own order is the pipeline order;
 * the client does not send a sequence number, because two sources of truth for an order can only
 * disagree.
 */
@Getter
@Setter
public class TransformationReq {

    private Long id;

    @NotNull
    private TransformationType transformationType;

    @Size(max = 500)
    private String pattern;

    @Size(max = 500)
    private String replacement;

    private String expression;

    private boolean enabled = true;
}
