package com.migrator.app.common.utils.common;

import org.springframework.beans.BeanUtils;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.stereotype.Component;

import java.beans.PropertyDescriptor;
import java.util.HashSet;
import java.util.Set;

/**
 * NOTE (kept identical to the reference on purpose, BACKEND_PROJECT_PATTERN.md §19-R1):
 * "empty" means null, "", Integer 0, and Double 0.0 - so numeric fields can never be set to
 * zero (or strings blanked) through this copy. If a save flow needs that, set the field
 * explicitly *after* calling copyNonNullProperties. This is deliberate: it's what lets
 * partial update requests omit fields without nulling out existing data.
 */
@Component
public class NullAwareBeanUtils {
    public void copyNonNullProperties(Object source, Object target) {
        BeanUtils.copyProperties(source, target, getNullPropertyNames(source));
    }

    public static String[] getNullPropertyNames(Object source) {
        final BeanWrapper src = new BeanWrapperImpl(source);
        PropertyDescriptor[] pds = src.getPropertyDescriptors();

        Set<String> emptyNames = new HashSet<>();
        for (PropertyDescriptor pd : pds) {
            Object srcValue = src.getPropertyValue(pd.getName());
            if (isNullOrEmpty(srcValue)) {
                emptyNames.add(pd.getName());
            }
        }
        return emptyNames.toArray(new String[0]);
    }

    private static boolean isNullOrEmpty(Object value) {
        return switch (value) {
            case null -> true;
            case String s -> s.isEmpty();
            case Integer i -> i == 0;
            case Double v -> v == 0.0;
            default -> false;
        };
    }
}
