package com.migrator.app.repo.rbac;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.rbac.RolePermission;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Simple row access only. The grant resolution query (join + DTO projection) lives in
 * {@link com.migrator.app.mapper.rbac.PermissionMapper}.
 */
@Repository
public interface RolePermissionRepository extends GenericRepo<RolePermission, Long> {

    @Query(value = "select * from role_permissions rp where rp.role_id = :roleId and rp.is_active = true", nativeQuery = true)
    List<RolePermission> findActiveByRole(@Param("roleId") Long roleId);

    @Modifying
    @Query(value = "delete from role_permissions where role_id = :roleId", nativeQuery = true)
    void deleteByRoleId(@Param("roleId") Long roleId);
}
