package com.migrator.app.repo.profile;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.profile.ProfileTableMapping;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;


@Repository
public interface ProfileTableMappingRepository extends GenericRepo<ProfileTableMapping, Long> {

    @Query(value = """
            select * from profile_table_mappings m
            where m.profile_id = ?1 and m.is_active = true
            order by m.execution_order, m.source_table
    """, nativeQuery = true)
    List<ProfileTableMapping> findByProfile(Long profileId);

    /** Only the tables a run would actually touch, in the order the profile states. */
    @Query(value = """
            select * from profile_table_mappings m
            where m.profile_id = ?1 and m.included = true and m.is_active = true
            order by m.execution_order, m.source_table
    """, nativeQuery = true)
    List<ProfileTableMapping> findIncludedByProfile(Long profileId);

    @Query(value = """
            select count(*) from profile_table_mappings m
            where m.profile_id = ?1 and m.included = true and m.is_active = true
    """, nativeQuery = true)
    long countIncludedByProfile(Long profileId);

    @Modifying
    @Query(value = "delete from profile_table_mappings where profile_id = ?1", nativeQuery = true)
    void deleteAllByProfile(Long profileId);

    @Modifying
    @Query(value = """
            delete from profile_table_mappings
            where profile_id in (select id from migration_profiles where project_id = ?1)
    """, nativeQuery = true)
    void deleteAllByProject(Long projectId);
}
