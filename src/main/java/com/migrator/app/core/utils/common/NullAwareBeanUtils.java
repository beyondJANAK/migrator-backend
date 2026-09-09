package com.migrator.app.core.utils.common;

import org.springframework.beans.BeanUtils;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.stereotype.Component;

import java.beans.PropertyDescriptor;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

/** Shallow bean mapping. Incompatible types, including String/enum pairs, are set by the caller. */
@Component
public class NullAwareBeanUtils {
    /** Partial updates skip only null; empty strings, zero and false are valid submitted values. */
    public void copyNonNullProperties(Object source, Object target, String... ignoredProperties) {
        Set<String> ignored = new HashSet<>(Arrays.asList(getNullPropertyNames(source)));
        ignored.addAll(Arrays.asList(ignoredProperties));
        BeanUtils.copyProperties(source, target, ignored.toArray(String[]::new));
    }

    /** Complete DTO/entity mapping, including nulls that intentionally clear a property. */
    public void copyProperties(Object source, Object target, String... ignoredProperties) {
        Set<String> ignored = new HashSet<>(Arrays.asList(ignoredProperties));
        var destination = new BeanWrapperImpl(target);
        // Null cannot be assigned to a primitive; retain its current/default value.
        Arrays.stream(getNullPropertyNames(source))
                .filter(destination::isWritableProperty)
                .filter(name -> destination.getPropertyType(name).isPrimitive())
                .forEach(ignored::add);
        BeanUtils.copyProperties(source, target, ignored.toArray(String[]::new));
    }

    public <T> T copy(Object source, Supplier<T> factory, String... ignoredProperties) {
        T target = factory.get();
        copyProperties(source, target, ignoredProperties);
        return target;
    }

    public <T> T copyForInsert(Object source, Supplier<T> factory, String... ignoredProperties) {
        Set<String> ignored = new HashSet<>(Arrays.asList(ignoredProperties));
        ignored.addAll(Set.of("id", "active", "createdDate", "createdBy", "modifiedDate", "modifiedBy"));
        return copy(source, factory, ignored.toArray(String[]::new));
    }

    public static String[] getNullPropertyNames(Object source) {
        var bean = new BeanWrapperImpl(source);
        return Arrays.stream(bean.getPropertyDescriptors())
                .map(PropertyDescriptor::getName)
                .filter(name -> bean.isReadableProperty(name) && bean.getPropertyValue(name) == null)
                .toArray(String[]::new);
    }
}
