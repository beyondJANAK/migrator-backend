package com.migrator.app.repo.connection;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.connection.DbConnection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface DbConnectionRepository extends GenericRepo<DbConnection, Long> {

    @Query(value = "select * from db_connections c where c.project_id = ?1 and c.code = ?2", nativeQuery = true)
    Optional<DbConnection> findByProjectAndCode(Long projectId, String code);

    @Query(value = """
            select * from db_connections c
            where c.project_id = ?1 and c.name ilike ?2 and c.is_active = true
    """, nativeQuery = true)
    Optional<DbConnection> findActiveByProjectAndName(Long projectId, String name);

    /** Hard delete when the owning project goes - credentials must not linger. */
    @Modifying
    @Query(value = "delete from db_connections where project_id = ?1", nativeQuery = true)
    void deleteAllByProject(Long projectId);
}
