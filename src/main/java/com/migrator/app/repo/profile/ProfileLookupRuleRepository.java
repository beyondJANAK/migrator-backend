package com.migrator.app.repo.profile;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.profile.ProfileLookupRule;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Rows belonging to one column mapping. They have no meaning without it, so every delete here is
 * permanent rather than a soft delete - a soft-deleted lookup rule whose column mapping is gone is a
 * row nothing can ever reach again.
 */
@Repository
public interface ProfileLookupRuleRepository extends GenericRepo<ProfileLookupRule, Long> {

    @Query(value = """
            select * from profile_lookup_rules c
            where c.column_mapping_id = ?1 and c.is_active = true
            order by c.id
    """, nativeQuery = true)
    List<ProfileLookupRule> findByColumnMapping(Long columnMappingId);

    /** Every row for a profile in one query, so a column grid costs one round trip and not N. */
    @Query(value = """
            select * from profile_lookup_rules c
            where c.profile_id = ?1 and c.is_active = true
            order by c.id
    """, nativeQuery = true)
    List<ProfileLookupRule> findByProfile(Long profileId);

    @Modifying
    @Query(value = "delete from profile_lookup_rules where column_mapping_id = ?1", nativeQuery = true)
    void deleteAllByColumnMapping(Long columnMappingId);

    @Modifying
    @Query(value = """
            delete from profile_lookup_rules
            where column_mapping_id in (select id from profile_column_mappings where table_mapping_id = ?1)
    """, nativeQuery = true)
    void deleteAllByTableMapping(Long tableMappingId);

    @Modifying
    @Query(value = "delete from profile_lookup_rules where profile_id = ?1", nativeQuery = true)
    void deleteAllByProfile(Long profileId);

    @Modifying
    @Query(value = """
            delete from profile_lookup_rules
            where profile_id in (select id from migration_profiles where project_id = ?1)
    """, nativeQuery = true)
    void deleteAllByProject(Long projectId);
}
