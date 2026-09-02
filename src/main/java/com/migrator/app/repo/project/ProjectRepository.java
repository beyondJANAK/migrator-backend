package com.migrator.app.repo.project;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.project.Project;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ProjectRepository extends GenericRepo<Project, Long> {

    /** Codes are stored uppercase (enforced by request validation), so this is a plain equality match. */
    @Query(value = "select * from projects p where p.code = ?1", nativeQuery = true)
    Optional<Project> findByCode(String code);

    /** Uniqueness spans archived and soft-deleted rows, so a name is never silently reused. */
    @Query(value = "select * from projects p where p.name ilike ?1", nativeQuery = true)
    Optional<Project> findByName(String name);

    /**
     * Whether this user created the project.
     *
     * <p>Access, not ownership. Somebody creating a project is on its screens immediately - before
     * anybody, themselves included, has been added as a member - so without this, creating a project
     * would lock you out of it.</p>
     */
    @Query(value = """
            select exists(select 1 from projects p
                          where p.id = ?1 and p.created_by = ?2 and p.is_active = true)
    """, nativeQuery = true)
    boolean isCreatedBy(Long projectId, Long userId);
}