package com.migrator.app.repo.rbac;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.rbac.UserRole;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface UserRoleRepository extends GenericRepo<UserRole, Long> {

    @Query("select ur from UserRole ur where ur.userId = :userId and ur.isActive = true")
    List<UserRole> findAllByUser(@Param("userId") Long userId);

    /** System-level assignments only (projectId is null). */
    @Query("select ur from UserRole ur where ur.userId = :userId and ur.projectId is null and ur.isActive = true")
    List<UserRole> findSystemRoles(@Param("userId") Long userId);

    @Query("select ur from UserRole ur where ur.userId = :userId and ur.projectId = :projectId and ur.isActive = true")
    List<UserRole> findProjectRoles(@Param("userId") Long userId, @Param("projectId") Long projectId);

    /** Distinct project ids this user has any active role in - drives the init projects list. */
    @Query("select distinct ur.projectId from UserRole ur where ur.userId = :userId and ur.projectId is not null and ur.isActive = true")
    List<Long> findAccessibleProjectIds(@Param("userId") Long userId);

    @Query("select count(ur) > 0 from UserRole ur where ur.roleId = :roleId and ur.isActive = true")
    boolean isRoleAssigned(@Param("roleId") Long roleId);

    /**
     * Bulk delete executes immediately, which matters when reassigning a user's roles in one
     * transaction - a derived delete would queue after the re-inserts and trip the unique
     * constraint (BACKEND_PROJECT_PATTERN.md §25).
     */
    @Modifying
    @Query("delete from UserRole ur where ur.userId = :userId and ur.projectId = :projectId")
    void deleteByUserAndProject(@Param("userId") Long userId, @Param("projectId") Long projectId);

    @Modifying
    @Query("delete from UserRole ur where ur.userId = :userId and ur.projectId is null")
    void deleteSystemRolesByUser(@Param("userId") Long userId);
}
