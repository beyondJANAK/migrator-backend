package com.migrator.app.repo.rbac;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.rbac.Role;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface RoleRepository extends GenericRepo<Role, Long> {

    /** ilike matches case-insensitively without wrapping the column in a function, so an index still applies. */
    @Query(value = "select * from roles r where r.name ilike ?1", nativeQuery = true)
    Optional<Role> findByName(String name);

    /** Codes are stored uppercase (enforced by request validation), so this is a plain equality match. */
    @Query(value = "select * from roles r where r.code = ?1", nativeQuery = true)
    Optional<Role> findByCode(String code);

    @Query(value = "select r.name from roles r where r.id in (?1)", nativeQuery = true)
    List<String> findNamesByIds(Collection<Long> ids);
}
