package com.migrator.app.dto.res.environment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One row of the environment switcher.
 *
 * <p>Narrower than {@code EnvironmentRes}: a picker fires on every keystroke, and display order,
 * member counts and descriptions are not what anyone reads while choosing one.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class EnvironmentPickRes {

    private Long id;

    private String code;

    private String name;

    /** Drives the badge in the picker — knowing before you switch matters more than after. */
    private boolean production;

    private int connectionCount;
}
