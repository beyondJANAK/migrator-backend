package com.migrator.app.repo.profile;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.profile.ProfileColumnMapping;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ProfileColumnMappingRepository extends GenericRepo<ProfileColumnMapping, Long> {

    @Query(value = """
            select * from profile_column_mappings c
            where c.table_mapping_id = ?1 and c.is_active = true
            order by c.ordinal_position, c.destination_column
    """, nativeQuery = true)
    List<ProfileColumnMapping> findByTableMapping(Long tableMappingId);

    @Query(value = """
            select * from profile_column_mappings c
            where c.profile_id = ?1 and c.is_active = true
            order by c.table_mapping_id, c.ordinal_position
    """, nativeQuery = true)
    List<ProfileColumnMapping> findByProfile(Long profileId);

    /**
     * How many columns each table mapping has, so the table list can show progress without one
     * query per row. Returned as {@code [tableMappingId, total, included]} tuples.
     */
    @Query(value = """
            select c.table_mapping_id,
                   count(*),
                   count(*) filter (where c.included = true)
            from profile_column_mappings c
            where c.profile_id = ?1 and c.is_active = true
            group by c.table_mapping_id
    """, nativeQuery = true)
    List<Object[]> countByProfileGroupedByTableMapping(Long profileId);

    @Modifying
    @Query(value = "delete from profile_column_mappings where table_mapping_id = ?1", nativeQuery = true)
    void deleteAllByTableMapping(Long tableMappingId);

    @Modifying
    @Query(value = "delete from profile_column_mappings where profile_id = ?1", nativeQuery = true)
    void deleteAllByProfile(Long profileId);

    @Modifying
    @Query(value = """
            delete from profile_column_mappings
            where profile_id in (select id from migration_profiles where project_id = ?1)
    """, nativeQuery = true)
    void deleteAllByProject(Long projectId);
}
