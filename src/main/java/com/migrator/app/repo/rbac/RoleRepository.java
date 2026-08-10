package com.migrator.app.repo.rbac;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.rbac.Role;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface RoleRepository extends GenericRepo<Role, Long> {

    @Query("select r from Role r where lower(r.name) = lower(:name)")
    Optional<Role> findByNameIgnoreCase(@Param("name") String name);

    @Query("select r from Role r where upper(r.code) = upper(:code)")
    Optional<Role> findByCode(@Param("code") String code);

    @Query("select r.name from Role r where r.id in :ids")
    List<String> findNamesByIds(@Param("ids") Collection<Long> ids);
}
