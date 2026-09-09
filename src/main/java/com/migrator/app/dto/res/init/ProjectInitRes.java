package com.migrator.app.dto.res.init;

import com.migrator.app.core.dto.res.DropdownRes;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ProjectInitRes {

    private Long id;

    private String name;

    /** Enabled environments this user may work in, in display order. */
    private List<DropdownRes> environments;
}
