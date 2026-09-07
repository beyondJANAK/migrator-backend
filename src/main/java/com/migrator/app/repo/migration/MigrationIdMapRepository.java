package com.migrator.app.repo.migration;

import com.migrator.app.entity.migration.MigrationIdMap;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * The identity map (docs/RELATIONSHIPS.md §3).
 *
 * <p>Two access patterns and nothing else: look one business key up, and clear a run's rows when it
 * has succeeded. Both go through the composite index; a query here that did not would be scanning a
 * table with a row per migrated entity.</p>
 *
 * <p>A plain {@code JpaRepository} rather than the app's {@code GenericRepo}, which is
 * soft-delete-aware and filters every read on {@code is_active}. These rows have no such column and
 * should not: a soft-deleted identity mapping is a row the engine would still have to skip while
 * still paying to index it, and there is no version of "this key was assigned, but archived" that
 * means anything.</p>
 */
@Repository
public interface MigrationIdMapRepository extends JpaRepository<MigrationIdMap, Long> {

    @Query(value = """
            select * from migration_id_map m
            where m.run_id = ?1 and m.logical_entity = ?2 and m.business_key_hash = ?3
            limit 1
    """, nativeQuery = true)
    Optional<MigrationIdMap> findOne(Long runId, String logicalEntity, String businessKeyHash);

    /**
     * The same lookup across an earlier run as well as this one.
     *
     * <p>A resume is a new run row continuing an old one's work, so "has this entity already been
     * written" has to be asked of both - otherwise the first batch after a resume re-inserts
     * everything the previous attempt committed.</p>
     */
    @Query(value = """
            select * from migration_id_map m
            where m.run_id in (?1, ?2) and m.logical_entity = ?3 and m.business_key_hash = ?4
            order by case when m.run_id = ?1 then 0 else 1 end
            limit 1
    """, nativeQuery = true)
    Optional<MigrationIdMap> findAcrossRuns(Long runId, Long previousRunId, String logicalEntity,
                                            String businessKeyHash);

    @Query(value = "select count(*) from migration_id_map m where m.run_id = ?1", nativeQuery = true)
    long countByRun(Long runId);

    @Query(value = """
            select * from migration_id_map m where m.run_id = ?1 order by m.id limit ?2
    """, nativeQuery = true)
    List<MigrationIdMap> findFirstByRun(Long runId, int limit);

    @Modifying
    /**
     * How many rows of one logical entity this run wrote (platform review §41).
     *
     * <p>The number reconciliation trusts. A count of the destination table cannot isolate one run
     * from everything else that has ever been written to it - a table that already held data, or
     * that a second run has since added to, legitimately holds more than this run put there. The
     * identity map holds exactly the keys this run created and nothing else.</p>
     */
    @Query(value = """
            select count(*) from migration_id_map m
            where m.run_id = ?1 and m.logical_entity = ?2
    """, nativeQuery = true)
    long countByRunAndEntity(Long runId, String logicalEntity);

    // --- slice 16, rollback -----------------------------------------------------------------------
    //
    // All four take a list of run ids rather than one. A paused-and-resumed migration records its
    // rows under each attempt's own run id, so undoing "the run" means undoing the chain - asking
    // only about the last attempt would leave everything the earlier ones wrote.

    /** How many rows this run chain wrote into one destination table. */
    @Query(value = """
            select count(*) from migration_id_map m
            where m.run_id in (?1) and m.destination_table = ?2
    """, nativeQuery = true)
    long countByRunsAndTable(List<Long> runIds, String destinationTable);

    /**
     * A page of destination keys to delete, oldest first.
     *
     * <p>Paged rather than loaded whole: a run can write ten million rows, and a rollback that read
     * every key into a list before deleting anything would need the heap to hold them all.</p>
     */
    @Query(value = """
            select m.destination_key from migration_id_map m
            where m.run_id in (?1) and m.destination_table = ?2
            order by m.id
            limit ?3
    """, nativeQuery = true)
    List<String> findKeysByRunsAndTable(List<Long> runIds, String destinationTable, int limit);

    /** The type the key column was declared as, for the cast on the way back out. */
    @Query(value = """
            select m.destination_key_type from migration_id_map m
            where m.run_id in (?1) and m.destination_table = ?2 and m.destination_key_type is not null
            limit 1
    """, nativeQuery = true)
    Optional<String> findKeyTypeByRunsAndTable(List<Long> runIds, String destinationTable);

    /**
     * Forgets one batch of keys once their rows are gone from the destination.
     *
     * <p>By key, not by table. Deleting the whole table's map rows after the first batch would end
     * the paging loop early - the next read would find nothing and the rest of the destination rows
     * would silently survive a rollback that reported success.</p>
     *
     * <p>Doing it per batch is also what makes a rollback resumable at batch granularity: the
     * destination delete and this one are on different databases and cannot share a transaction, so
     * the destination is cleared first. A failure between the two leaves keys in the map whose rows
     * are already gone, and a second attempt deletes nothing and clears them - which is the safe
     * direction for the pair to fail in.</p>
     */
    @Modifying
    @Query(value = """
            delete from migration_id_map
            where run_id in (?1) and destination_table = ?2 and destination_key in (?3)
    """, nativeQuery = true)
    int deleteByRunsAndTableAndKeys(List<Long> runIds, String destinationTable, List<String> keys);

    /** Clears whatever is left for one table - the sweep after the paging loop has finished. */
    @Modifying
    @Query(value = """
            delete from migration_id_map
            where run_id in (?1) and destination_table = ?2
    """, nativeQuery = true)
    int deleteByRunsAndTable(List<Long> runIds, String destinationTable);

    @Modifying
    @Query(value = "delete from migration_id_map where run_id = ?1", nativeQuery = true)
    void deleteAllByRun(Long runId);

    @Modifying
    @Query(value = """
            delete from migration_id_map
            where run_id in (select id from migration_runs where project_id = ?1)
    """, nativeQuery = true)
    void deleteAllByProject(Long projectId);
}
