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
}
