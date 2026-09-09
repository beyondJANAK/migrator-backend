package com.migrator.app.core.mybatis;

import com.fasterxml.jackson.core.type.TypeReference;
import com.migrator.app.dto.res.init.ModuleRes;

import java.util.List;

public class ModuleListTypeHandler extends JsonTypeHandler<List<ModuleRes>> {
    public ModuleListTypeHandler() {
        super(new TypeReference<>() {});
    }
}
