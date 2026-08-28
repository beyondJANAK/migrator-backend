package com.migrator.app.repo.migration;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.migration.MigrationFailedRecord;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MigrationFailedRecordRepository extends GenericRepo<MigrationFailedRecord, Long> {

    @Query(value = """
            select * from migration_failed_records f
            where f.run_id = ?1 and f.is_active = true
            order by f.id
            limit ?2
    """, nativeQuery = true)
    List<MigrationFailedRecord> findByRun(Long runId, int limit);

    /** The report's headline: what failed, by category, with counts rather than a list of rows. */
    @Query(value = """
            select f.error_category, f.error_column, f.error_message, count(*) as occurrences
            from migration_failed_records f
            where f.run_id = ?1 and f.is_active = true
            group by f.error_category, f.error_column, f.error_message
            order by count(*) desc
            limit ?2
    """, nativeQuery = true)
    List<Object[]> summariseByRun(Long runId, int limit);

    @Modifying
    @Query(value = """
            delete from migration_failed_records
            where run_id in (select id from migration_runs where project_id = ?1)
    """, nativeQuery = true)
    void deleteAllByProject(Long projectId);

    // --- slice 9: retrying --------------------------------------------------------------------

    /**
     * The records a "retry everything" pass would take, oldest first and bounded.
     *
     * <p>Ordered by table then id, not by id alone. The retry opens one writer per table pairing and
     * an interleaved order would reopen the same statement over and over; grouping them means one
     * prepared insert per table, which is the difference between a retry of a thousand rows costing
     * a thousand statement preparations and costing a handful.</p>
     */
    @Query(value = """
            select * from migration_failed_records f
            where f.run_id = ?1 and f.is_active = true and f.status = 'OPEN'
              and (?2 = '' or f.failure_kind = ?2)
            order by f.table_mapping_id, f.id
            limit ?3
    """, nativeQuery = true)
    List<MigrationFailedRecord> findRetryable(Long runId, String failureKind, int limit);

    /** The chosen records, in the same table-grouped order, and only ones still worth retrying. */
    @Query(value = """
            select * from migration_failed_records f
            where f.id in (?1) and f.run_id = ?2 and f.is_active = true and f.status = 'OPEN'
            order by f.table_mapping_id, f.id
    """, nativeQuery = true)
    List<MigrationFailedRecord> findRetryableByIds(List<Long> ids, Long runId);

    /** The chosen records whatever state they are in - correcting and discarding are not retries. */
    @Query(value = """
            select * from migration_failed_records f
            where f.id in (?1) and f.run_id = ?2 and f.is_active = true
            order by f.id
    """, nativeQuery = true)
    List<MigrationFailedRecord> findByIds(List<Long> ids, Long runId);

    @Query(value = """
            select count(*) from migration_failed_records f
            where f.run_id = ?1 and f.is_active = true and f.status = 'OPEN'
              and (?2 = '' or f.failure_kind = ?2)
    """, nativeQuery = true)
    long countRetryable(Long runId, String failureKind);

    /** Counts per status for the screen's header, in one round trip rather than four. */
    @Query(value = """
            select f.status, count(*)
            from migration_failed_records f
            where f.run_id = ?1 and f.is_active = true
            group by f.status
    """, nativeQuery = true)
    List<Object[]> countByStatus(Long runId);

    /** Everything matching the screen's filters, for the export. Bounded, and not paged. */
    @Query(value = """
            select * from migration_failed_records f
            where f.run_id = ?1 and f.is_active = true
              and (?2 = '' or f.status = ?2)
              and (?3 = '' or f.failure_kind = ?3)
              and (?4 = '' or f.error_category = ?4)
              and (?5 = '' or f.destination_table = ?5)
            order by f.destination_table, f.id
            limit ?6
    """, nativeQuery = true)
    List<MigrationFailedRecord> findForExport(Long runId, String status, String failureKind,
                                              String errorCategory, String destinationTable,
                                              int limit);

    /** The distinct destination tables in a run's queue, for the screen's table filter. */
    @Query(value = """
            select distinct f.destination_table from migration_failed_records f
            where f.run_id = ?1 and f.is_active = true
            order by f.destination_table
    """, nativeQuery = true)
    List<String> findTables(Long runId);
}
