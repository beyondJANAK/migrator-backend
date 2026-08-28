package com.migrator.app.repo.profile;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.profile.ProfileSourceJoin;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Joined source tables, hanging off one table mapping. Like the other mapping children these have
 * no meaning without their parent, so every delete is permanent rather than soft - a soft-deleted
 * join whose table mapping is gone is a row nothing can ever reach again.
 */
@Repository
public interface ProfileSourceJoinRepository extends GenericRepo<ProfileSourceJoin, Long> {

    @Query(value = """
            select * from profile_source_joins j
            where j.table_mapping_id = ?1 and j.is_active = true
            order by j.execution_order, j.id
    """, nativeQuery = true)
    List<ProfileSourceJoin> findByTableMapping(Long tableMappingId);

    /** Every join for a profile in one query, so listing the mappings costs one round trip and not N. */
    @Query(value = """
            select * from profile_source_joins j
            where j.profile_id = ?1 and j.is_active = true
            order by j.table_mapping_id, j.execution_order, j.id
    """, nativeQuery = true)
    List<ProfileSourceJoin> findByProfile(Long profileId);

    @Modifying
    @Query(value = "delete from profile_source_joins where table_mapping_id = ?1", nativeQuery = true)
    void deleteAllByTableMapping(Long tableMappingId);

    @Modifying
    @Query(value = "delete from profile_source_joins where profile_id = ?1", nativeQuery = true)
    void deleteAllByProfile(Long profileId);

    @Modifying
    @Query(value = """
            delete from profile_source_joins
            where profile_id in (select id from migration_profiles where project_id = ?1)
    """, nativeQuery = true)
    void deleteAllByProject(Long projectId);
}
