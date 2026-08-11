package com.migrator.app.repo.rbac;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.rbac.UserRole;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface UserRoleRepository extends GenericRepo<UserRole, Long> {

    /**
     * Assignments for one scope. A null {@code projectId} selects the system-level rows
     * (project_id is null); a value selects that project's rows. The branch is in the SQL, so
     * there is one query instead of two nearly identical ones.
     */
    @Query(value = """
            select * from user_roles ur
            where ur.user_id = ?1
              and ur.is_active = true
              and ((cast(?2 as bigint) is null and ur.project_id is null) or ur.project_id = ?2)
    """, nativeQuery = true)
    List<UserRole> findRoles(Long userId, Long projectId);

    /** Distinct project ids this user has any active role in - drives the init projects list. */
    @Query(value = """
            select distinct ur.project_id from user_roles ur
            where ur.user_id = ?1 and ur.project_id is not null and ur.is_active = true
    """, nativeQuery = true)
    List<Long> findAccessibleProjectIds(Long userId);

    @Query(value = "select exists(select 1 from user_roles ur where ur.role_id = ?1 and ur.is_active = true)", nativeQuery = true)
    boolean isRoleAssigned(Long roleId);

    /**
     * Clears one scope's assignments. Bulk delete executes immediately, which matters when
     * reassigning roles in a single transaction - a derived delete would queue after the
     * re-inserts and trip the unique constraint (BACKEND_PROJECT_PATTERN.md §25).
     */
    @Modifying
    @Query(value = """
            delete from user_roles
            where user_id = ?1
              and ((cast(?2 as bigint) is null and project_id is null) or project_id = ?2)
    """, nativeQuery = true)
    void deleteByUserAndScope(Long userId, Long projectId);

    /** Every assignment across every scope - used when a user is deleted. */
    @Modifying
    @Query(value = "delete from user_roles where user_id = ?1", nativeQuery = true)
    void deleteAllByUser(Long userId);
}
