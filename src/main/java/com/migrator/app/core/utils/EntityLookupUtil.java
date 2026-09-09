package com.migrator.app.core.utils;

import com.migrator.app.core.base.entity.AuditEntity;
import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.core.config.CustomMessageSource;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.common.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.function.Supplier;

@Component
public class EntityLookupUtil {
    private static CustomMessageSource messageSource;

    public EntityLookupUtil(CustomMessageSource customMessageSource) {
        messageSource = customMessageSource;
    }

    /** Mandatory active-row lookup. Null id or missing/soft-deleted row -> 404. */
    public static <T extends AuditEntity> T findByIdOrThrow(GenericRepo<T, Long> repository, Long id, String entityName) {
        if (id == null) {
            throw new ResourceNotFoundException(messageSource.get(Message.NOT_FOUND.getCode(), entityName));
        }
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(messageSource.get(Message.NOT_FOUND.getCode(), entityName)));
    }

    /**
     * Save-or-update entry point. {@code id == null} -> fresh transient entity (create).
     * {@code id} present + active row exists -> managed entity (update).
     * {@code id} present but no active row -> 404 (a stale/invalid id can never silently create a duplicate).
     */
    public static <T extends AuditEntity> T findByIdOrNew(GenericRepo<T, Long> repository, Long id, Supplier<T> supplier) {
        return Optional.ofNullable(id)
                .map(value -> repository.findById(value)
                        .orElseThrow(() -> new ResourceNotFoundException(messageSource.get(Message.NOT_FOUND.getCode(),
                                StringUtils.toTitleSpaced(supplier.get().getClass().getSimpleName())))))
                .orElseGet(supplier);
    }

    public static <T extends AuditEntity> T findByIdOrNew(GenericRepo<T, Long> repository, Long id, Supplier<T> supplier, String entityName) {
        return Optional.ofNullable(id)
                .map(value -> repository.findById(value)
                        .orElseThrow(() -> new ResourceNotFoundException(messageSource.get(Message.NOT_FOUND.getCode(), entityName))))
                .orElseGet(supplier);
    }

    /** Same as findByIdOrThrow but reaches soft-deleted/toggled-off rows too. */
    public static <T extends AuditEntity> T findInactiveByIdOrThrow(GenericRepo<T, Long> repository, Long id, String entityName) {
        if (id == null) {
            throw new ResourceNotFoundException(messageSource.get(Message.NOT_FOUND.getCode(), entityName));
        }
        return repository.findInActiveById(id)
                .orElseThrow(() -> new ResourceNotFoundException(messageSource.get(Message.NOT_FOUND.getCode(), entityName)));
    }

    /** Optional lookup - null id, missing row, or soft-deleted row all return null. Never throws. */
    public static <T extends AuditEntity> T findByIdOrNull(GenericRepo<T, Long> repository, Long id) {
        if (id == null) return null;
        return repository.findById(id).orElse(null);
    }

    /** Existence guard without loading the row. */
    public static <T extends AuditEntity> void existsByIdOrThrow(GenericRepo<T, Long> repository, Long id, String entityName) {
        if (id == null || !repository.check(id)) {
            throw new ResourceNotFoundException(messageSource.get(Message.NOT_FOUND.getCode(), entityName));
        }
    }

    /** Lookup-then-soft-delete. Throws 404 if no active row exists. */
    public static <T extends AuditEntity> Boolean deleteById(GenericRepo<T, Long> repository, Long id, String entityName) {
        AuditEntity entity = findByIdOrThrow(repository, id, entityName);
        repository.deleteById((Long) entity.getId());
        return true;
    }
}
