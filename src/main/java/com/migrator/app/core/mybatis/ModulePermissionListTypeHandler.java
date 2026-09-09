package com.migrator.app.core.mybatis;

import com.fasterxml.jackson.core.type.TypeReference;
import com.migrator.app.dto.res.rbac.ModulePermissionRes;

import java.util.List;

public class ModulePermissionListTypeHandler extends JsonTypeHandler<List<ModulePermissionRes>> {
    public ModulePermissionListTypeHandler() {
        super(new TypeReference<>() {});
    }
}
