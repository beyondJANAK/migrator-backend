package com.migrator.app.dto.res.init;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class InitRes {

    private CurrentUserRes user;

    /** Every module the user's roles grant something on, of either scope. */
    private List<ModuleRes> modules;

    /** Projects the user may open, each with the environments their membership reaches. */
}
