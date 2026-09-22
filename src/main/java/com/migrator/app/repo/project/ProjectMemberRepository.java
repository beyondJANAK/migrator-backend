package com.migrator.app.repo.project;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.project.ProjectMember;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Row access and the membership question authorization asks: is this user on the project.
 */
@Repository
public interface ProjectMemberRepository extends GenericRepo<ProjectMember, Long> {

    @Query(value = """
            select exists(select 1 from project_members pm
                           where pm.user_id = ?1 and pm.project_id = ?2 and pm.is_active = true)
    """, nativeQuery = true)
    boolean isMember(Long userId, Long projectId);

    @Query(value = """
            select * from project_members pm
            where pm.user_id = ?1 and pm.project_id = ?2 and pm.is_active = true
    """, nativeQuery = true)
    List<ProjectMember> findByUserAndProject(Long userId, Long projectId);

    @Modifying
    @Query(value = "delete from project_members where user_id = ?1 and project_id = ?2", nativeQuery = true)
    void deleteByUserAndProject(Long userId, Long projectId);

    @Modifying
    @Query(value = "delete from project_members where project_id = ?1", nativeQuery = true)
    void deleteAllByProject(Long projectId);

    @Modifying
    @Query(value = "delete from project_members where user_id = ?1", nativeQuery = true)
    void deleteAllByUser(Long userId);
}
