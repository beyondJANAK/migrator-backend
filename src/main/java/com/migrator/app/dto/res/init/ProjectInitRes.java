package com.migrator.app.dto.res.init;

import com.migrator.app.core.dto.res.DropdownRes;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * One project the current user may work in, with the environments their assignment reaches.
 *
 * <p>Carried inside {@link InitRes} rather than fetched per project. It can be: permissions are
 * app-wide now, so a project contributes only its name and its environments - a handful of strings
 * either way, whether the user is on one project or fifty.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ProjectInitRes {

    private Long id;

    private String name;

    /** Enabled environments this user may work in, in display order. */
    private List<DropdownRes> environments;
}
