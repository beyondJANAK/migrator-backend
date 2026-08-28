package com.migrator.app.repo.migration;

import com.migrator.app.entity.migration.MigrationRecordEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * The failed-record history.
 *
 * <p>Plain {@code JpaRepository} rather than {@code GenericRepo}: the base repository's whole
 * purpose is soft delete, and these rows are never deleted at all. Inheriting an
 * {@code is_active = false} they would never use would only make the history look optional.</p>
 */
@Repository
public interface MigrationRecordEventRepository extends JpaRepository<MigrationRecordEvent, Long> {

    /** Oldest first - a history is read forwards. */
    @Query(value = """
            select * from migration_record_events e
            where e.failed_record_id = ?1
            order by e.id
    """, nativeQuery = true)
    List<MigrationRecordEvent> findByRecord(Long failedRecordId);

    @Modifying
    @Query(value = """
            delete from migration_record_events
            where run_id in (select id from migration_runs where project_id = ?1)
    """, nativeQuery = true)
    void deleteAllByProject(Long projectId);
}
