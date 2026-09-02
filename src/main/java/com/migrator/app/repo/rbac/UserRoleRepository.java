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
     * The roles a user holds. Roles are app-wide and decide <b>what</b> a user may do anywhere;
     * {@code project_members} decides <b>where</b> that applies. A PROJECT-scope check is the
     * conjunction of the two - see {@code PermissionService}.
     */
    @Query(value = "select * from user_roles ur where ur.user_id = ?1 and ur.is_active = true", nativeQuery = true)
    List<UserRole> findRoles(Long userId);

    @Query(value = "select exists(select 1 from user_roles ur where ur.role_id = ?1 and ur.is_active = true)", nativeQuery = true)
    boolean isRoleAssigned(Long roleId);

    /**
     * Clears a user's roles before they are rewritten. Bulk delete executes immediately, which
     * matters when reassigning in a single transaction - a derived delete would queue after the
     * re-inserts and trip the unique constraint (BACKEND_PROJECT_PATTERN.md §25).
     */
    @Modifying
    @Query(value = "delete from user_roles where user_id = ?1", nativeQuery = true)
    void deleteAllByUser(Long userId);

    /**
     * Whether this user holds a role with the given code, app-wide.
     *
     * <p>Used for the one role the application itself reasons about: the seeded
     * {@code ADMINISTRATOR}. Everything else about a role is data an admin edits; being the system
     * administrator is a fact the code has to be able to ask about, because it is what decides who
     * reaches every project without being enrolled in each one.</p>
     */
    @Query(value = """
            select exists(select 1 from user_roles ur
                          join roles r on r.id = ur.role_id
                          where ur.user_id = ?1 and ur.is_active = true
                            and r.code = ?2 and r.is_active = true)
    """, nativeQuery = true)
    boolean hasRoleCode(Long userId, String roleCode);
}