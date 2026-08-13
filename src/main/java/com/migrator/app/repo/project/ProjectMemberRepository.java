package com.migrator.app.repo.project;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.project.ProjectMember;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Row access and the two membership questions authorization asks: "is this user on the project"
 * and "does their membership reach this environment".
 */
@Repository
public interface ProjectMemberRepository extends GenericRepo<ProjectMember, Long> {

    @Query(value = """
            select exists(select 1 from project_members pm
                           where pm.user_id = ?1 and pm.project_id = ?2 and pm.is_active = true)
    """, nativeQuery = true)
    boolean isMember(Long userId, Long projectId);

    /**
     * A whole-project row (null environment) satisfies any environment, which is why the predicate
     * accepts either. The branch lives in SQL so a membership check is always one round trip.
     */
    @Query(value = """
            select exists(select 1 from project_members pm
                           where pm.user_id = ?1
                             and pm.project_id = ?2
                             and pm.is_active = true
                             and (pm.environment_id is null or pm.environment_id = ?3))
    """, nativeQuery = true)
    boolean coversEnvironment(Long userId, Long projectId, Long environmentId);

    @Query(value = """
            select * from project_members pm
            where pm.user_id = ?1 and pm.project_id = ?2 and pm.is_active = true
    """, nativeQuery = true)
    List<ProjectMember> findByUserAndProject(Long userId, Long projectId);

    /** Whether the member is assigned to the project as a whole rather than to named environments. */
    @Query(value = """
            select exists(select 1 from project_members pm
                           where pm.user_id = ?1 and pm.project_id = ?2
                             and pm.environment_id is null and pm.is_active = true)
    """, nativeQuery = true)
    boolean coversWholeProject(Long userId, Long projectId);

    /** Replaces one member's assignment; bulk delete flushes before the re-inserts (§25). */
    @Modifying
    @Query(value = "delete from project_members where user_id = ?1 and project_id = ?2", nativeQuery = true)
    void deleteByUserAndProject(Long userId, Long projectId);

    @Modifying
    @Query(value = "delete from project_members where project_id = ?1", nativeQuery = true)
    void deleteAllByProject(Long projectId);

    @Modifying
    @Query(value = "delete from project_members where user_id = ?1", nativeQuery = true)
    void deleteAllByUser(Long userId);

    /**
     * Used when an environment is deleted. A member assigned only to it is left with no rows at
     * all, which correctly removes them from the project rather than silently widening them to it.
     */
    @Modifying
    @Query(value = "delete from project_members where environment_id = ?1", nativeQuery = true)
    void deleteAllByEnvironment(Long environmentId);
}
