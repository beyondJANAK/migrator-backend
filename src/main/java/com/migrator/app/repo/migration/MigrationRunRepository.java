package com.migrator.app.repo.migration;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.migration.MigrationRun;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface MigrationRunRepository extends GenericRepo<MigrationRun, Long> {

    @Transactional
    @Modifying
    @Query(value="update migration_runs set status='RUNNING', lock_version=lock_version+1 where id=?1 and status='PENDING' and (not destination_production or approved_by is not null)", nativeQuery=true)
    int claim(Long runId);

    @Transactional
    @Modifying
    @Query(value="update migration_runs set started_at=coalesce(started_at,?2),total_rows=?3 where id=?1",nativeQuery=true)
    void recordStart(Long runId, LocalDateTime startedAt,long totalRows);

    @Transactional(propagation=org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    @Modifying
    @Query(value="update migration_runs set status='PAUSED',error_message='Execution queue is full; resume to retry.' where id=?1 and status='PENDING'",nativeQuery=true)
    void rejectedDispatch(Long runId);

    /**
     * Runs that still hold, or are waiting for, an execution slot.
     *
     * <p>Read on startup: a run left RUNNING by an application that stopped is not running any
     * more, and something has to say so or it stays that way forever.</p>
     */
    @Query(value = """
            select * from migration_runs r
            where r.status in ('PENDING', 'RUNNING', 'PAUSING', 'CANCELLING')
              and r.is_active = true
            order by r.id
    """, nativeQuery = true)
    List<MigrationRun> findActive();

    /** Whether this profile already has a run in flight - two at once would race on every table. */
    @Query(value = """
            select count(*) from migration_runs r
            where r.profile_id = ?1
              and r.status in ('PENDING', 'RUNNING', 'PAUSING', 'CANCELLING', 'AWAITING_APPROVAL')
              and r.is_active = true
    """, nativeQuery = true)
    long countActiveByProfile(Long profileId);

    @Query(value = """
            select * from migration_runs r
            where r.project_id = ?1 and r.is_active = true
            order by r.id desc
    """, nativeQuery = true)
    List<MigrationRun> findByProject(Long projectId);

    /**
     * Adds a batch's counts to a run, touching nothing else.
     *
     * <p>Deliberately not {@code save(run)}. Two threads write this row: the engine, adding counts
     * after every batch, and whichever request thread has just asked the run to pause or cancel.
     * Saving the whole entity from the engine writes back the status it read minutes ago, so a
     * pause request lands and is immediately overwritten by the next batch - the run acknowledges
     * the pause and then never pauses. Only the columns this thread owns are written here.</p>
     */
    @Transactional
    @Modifying
    @Query(value = """
            update migration_runs
            set processed_rows = processed_rows + ?2,
                success_rows   = success_rows + ?3,
                failed_rows    = failed_rows + ?4,
                skipped_rows   = skipped_rows + ?5,
                current_table  = ?6
            where id = ?1
    """, nativeQuery = true)
    void addProgress(Long runId, long processed, long success, long failed, long skipped,
                     String currentTable);

    /** The status alone, for the engine's own transitions. Same reasoning as {@link #addProgress}. */
    @Transactional
    @Modifying
    @Query(value = """
            update migration_runs
            set status = ?2,
                finished_at = ?3,
                current_table = ?4,
                error_message = ?5
            where id = ?1
    """, nativeQuery = true)
    void updateStatus(Long runId, String status, LocalDateTime finishedAt,
                      String currentTable, String errorMessage);

    @Modifying
    @Query(value = "delete from migration_runs where project_id = ?1", nativeQuery = true)
    void deleteAllByProject(Long projectId);
}
