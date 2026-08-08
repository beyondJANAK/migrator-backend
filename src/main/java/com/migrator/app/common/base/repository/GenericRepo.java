package com.migrator.app.common.base.repository;

import com.migrator.app.common.base.entity.BaseEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.transaction.annotation.Transactional;

import java.io.Serializable;
import java.util.List;
import java.util.Optional;

/**
 * Soft-delete-aware base repository. Every repository extending this gets active-only
 * reads, soft delete (is_active = false), and explicit escape hatches for inactive rows -
 * ported from the reference shared-library's GenericRepo (see BACKEND_PROJECT_PATTERN.md §11.2).
 */
@NoRepositoryBean
public interface GenericRepo<T extends BaseEntity, ID extends Serializable> extends
        JpaSpecificationExecutor<T>,
        JpaRepository<T, ID> {

    @Override
    @Transactional(readOnly = true)
    @Query("select e from #{#entityName} e where e.id = ?1 and e.isActive = true")
    Optional<T> findById(ID id);

    @Transactional(readOnly = true)
    @Query("select e from #{#entityName} e where e.id = ?1")
    Optional<T> findInActiveById(ID id);

    @Override
    @Transactional(readOnly = true)
    @Query("select e from #{#entityName} e where e.isActive = true")
    List<T> findAll();

    @Transactional(readOnly = true)
    @Query("select e from #{#entityName} e ")
    List<T> findAllNonActiveAndActive();

    @Override
    @Transactional(readOnly = true)
    @Query("select e from #{#entityName} e where e.id in ?1 and e.isActive = true")
    List<T> findAllById(Iterable<ID> ids);

    @Override
    @Query("update #{#entityName} e set e.isActive = false where e.id = ?1")
    @Transactional
    @Modifying
    void deleteById(ID id);

    @Query("update #{#entityName} e set e.isActive = true where e.id = ?1")
    @Transactional
    @Modifying
    void activeById(ID id);

    @Override
    @Transactional
    @SuppressWarnings("unchecked")
    default void delete(T entity) {
        deleteById((ID) entity.getId());
    }

    @Override
    @Transactional
    @SuppressWarnings("unchecked")
    default void deleteAll(Iterable<? extends T> entities) {
        entities.forEach(entity -> deleteById((ID) entity.getId()));
    }

    @Query("select exists(select 1 from #{#entityName} e where e.id = ?1 and e.isActive = true)")
    boolean check(ID id);

    @Query("delete from #{#entityName} e where e.id = ?1")
    @Transactional
    @Modifying
    void deletePermanentlyById(ID id);

    @Transactional
    @SuppressWarnings("unchecked")
    default void deleteAllPermanently(Iterable<? extends T> entities) {
        entities.forEach(entity -> deletePermanentlyById((ID) entity.getId()));
    }
}
