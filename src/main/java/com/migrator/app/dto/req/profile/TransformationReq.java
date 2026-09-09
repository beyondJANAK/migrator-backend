package com.migrator.app.dto.req.profile;

import com.migrator.app.core.annotation.ValidEnum;
import com.migrator.app.enums.profile.TransformationType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TransformationReq {

    private Long id;

    @NotNull
    @ValidEnum(enumClass = TransformationType.class)
    private String transformationType;

    @Size(max = 500)
    private String pattern;

    @Size(max = 500)
    private String replacement;

    private String expression;

    private boolean enabled = true;
}
