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
