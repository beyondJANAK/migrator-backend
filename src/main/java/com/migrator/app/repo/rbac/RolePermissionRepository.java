package com.migrator.app.repo.rbac;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.dto.res.rbac.PermissionGrant;
import com.migrator.app.entity.rbac.RolePermission;
import com.migrator.app.enums.rbac.ModuleScope;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface RolePermissionRepository extends GenericRepo<RolePermission, Long> {

    @Query("select rp from RolePermission rp where rp.roleId = :roleId and rp.isActive = true")
    List<RolePermission> findActiveByRole(@Param("roleId") Long roleId);

    /**
     * Resolves every grant held by the given roles, restricted to one module scope. One query per
     * init call / cache miss - all filtering pushed into SQL rather than done in Java
     * (BACKEND_PROJECT_PATTERN.md §13).
     */
    @Query("""
            select new com.migrator.app.dto.res.rbac.PermissionGrant(m.code, m.scope, rp.action)
            from RolePermission rp
            join AppModule m on m.id = rp.moduleId and m.isActive = true
            where rp.roleId in :roleIds and rp.isActive = true and m.scope = :scope
            """)
    List<PermissionGrant> findGrants(@Param("roleIds") Collection<Long> roleIds,
                                     @Param("scope") ModuleScope scope);

    @Modifying
    @Query("delete from RolePermission rp where rp.roleId = :roleId")
    void deleteByRoleId(@Param("roleId") Long roleId);
}
