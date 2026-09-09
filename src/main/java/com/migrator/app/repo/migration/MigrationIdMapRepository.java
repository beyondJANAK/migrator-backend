package com.migrator.app.repo.migration;

import com.migrator.app.entity.migration.MigrationIdMap;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MigrationIdMapRepository extends JpaRepository<MigrationIdMap, Long> {

    @Query(value = """
            select * from migration_id_map m
            where m.run_id = ?1 and m.logical_entity = ?2 and m.business_key_hash = ?3
            limit 1
    """, nativeQuery = true)
    Optional<MigrationIdMap> findOne(Long runId, String logicalEntity, String businessKeyHash);

    @Query(value = """
            select * from migration_id_map m
            where m.run_id in (?1, ?2) and m.logical_entity = ?3 and m.business_key_hash = ?4
            order by case when m.run_id = ?1 then 0 else 1 end
            limit 1
    """, nativeQuery = true)
    Optional<MigrationIdMap> findAcrossRuns(Long runId, Long previousRunId, String logicalEntity, String businessKeyHash);

    @Query(value = "select count(*) from migration_id_map m where m.run_id = ?1", nativeQuery = true)
    long countByRun(Long runId);

    @Query(value = """
            select * from migration_id_map m where m.run_id = ?1 order by m.id limit ?2
    """, nativeQuery = true)
    List<MigrationIdMap> findFirstByRun(Long runId, int limit);

    @Modifying

    @Query(value = """
            select count(*) from migration_id_map m
            where m.run_id = ?1 and m.logical_entity = ?2
    """, nativeQuery = true)
    long countByRunAndEntity(Long runId, String logicalEntity);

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
