package com.migrator.app.core.utils.common;

import java.util.List;

public final class CollectionUtils {
    private CollectionUtils() {}

    public static <T> List<T> orEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }
}
