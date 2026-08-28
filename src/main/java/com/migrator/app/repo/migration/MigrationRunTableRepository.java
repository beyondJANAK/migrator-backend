package com.migrator.app.repo.migration;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.migration.MigrationRunTable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MigrationRunTableRepository extends GenericRepo<MigrationRunTable, Long> {

    /** In the order the run resolved, which is the order they are written and reported in. */
    @Query(value = """
            select * from migration_run_tables t
            where t.run_id = ?1 and t.is_active = true
            order by t.run_order, t.id
    """, nativeQuery = true)
    List<MigrationRunTable> findByRun(Long runId);

    @Modifying
    @Query(value = """
            delete from migration_run_tables
            where run_id in (select id from migration_runs where project_id = ?1)
    """, nativeQuery = true)
    void deleteAllByProject(Long projectId);
}
