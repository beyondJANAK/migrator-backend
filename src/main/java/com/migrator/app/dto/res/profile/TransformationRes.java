package com.migrator.app.dto.res.profile;

import com.migrator.app.enums.profile.TransformationType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One saved transformation step (§12), in pipeline order. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TransformationRes {

    private Long id;

    private TransformationType transformationType;

    private int sequenceOrder;

    private String pattern;

    private String replacement;

    private String expression;

    private boolean enabled;
}
