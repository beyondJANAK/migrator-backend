package com.migrator.app.common.utils;

import com.migrator.app.common.base.entity.AuditEntity;
import com.migrator.app.common.base.repository.GenericRepo;
import com.migrator.app.common.config.CustomMessageSource;
import com.migrator.app.common.enums.Message;
import com.migrator.app.common.exception.ResourceNotFoundException;
import com.migrator.app.common.utils.common.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * Centralized find-or-throw / find-or-new / soft-delete lookups. All methods are static and
 * generic over T extends AuditEntity, requiring a repository extending GenericRepo - which is
 * what makes every lookup soft-delete aware (BACKEND_PROJECT_PATTERN.md §6).
 *
 * <p>Ported from the reference shared-library with the R3 fix already applied: every lookup
 * is null-id-safe. In the original, {@code findByIdOrNull(repo, null)} and
 * {@code findByIdOrThrow(repo, null, ...)} called {@code repository.findById(null)} directly,
 * which throws a raw Spring {@code InvalidDataAccessApiUsageException} instead of behaving per
 * the method's contract. Here, a null id short-circuits to the documented behavior (404 / null)
 * without touching the repository.</p>
 */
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

    /** Same as the 2-arg form but with an explicit entity-name label (preferred - see pattern doc §6.1). */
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
