package com.migrator.app.repo.environment;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.environment.Environment;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface EnvironmentRepository extends GenericRepo<Environment, Long> {

    /** Codes are unique per project, not globally - two projects may both have a {@code DEV}. */
    @Query(value = "select * from environments e where e.project_id = ?1 and e.code = ?2", nativeQuery = true)
    Optional<Environment> findByProjectAndCode(Long projectId, String code);

    @Query(value = """
            select * from environments e
            where e.project_id = ?1 and e.name ilike ?2 and e.is_active = true
    """, nativeQuery = true)
    Optional<Environment> findActiveByProjectAndName(Long projectId, String name);

    @Query(value = "select count(*) from environments e where e.project_id = ?1 and e.is_active = true", nativeQuery = true)
    long countByProject(Long projectId);

    /** Next free slot, so a newly created environment lands at the end of the list. */
    @Query(value = """
            select coalesce(max(e.display_order), 0) + 1 from environments e
            where e.project_id = ?1 and e.is_active = true
    """, nativeQuery = true)
    int nextDisplayOrder(Long projectId);

    @Modifying
    @Query(value = "update environments set display_order = ?3 where id = ?2 and project_id = ?1", nativeQuery = true)
    void updateDisplayOrder(Long projectId, Long environmentId, int displayOrder);

    /** Hard delete on project removal - see {@code ProjectService#deleteProject}. */
    @Modifying
    @Query(value = "delete from environments where project_id = ?1", nativeQuery = true)
    void deleteAllByProject(Long projectId);
}
