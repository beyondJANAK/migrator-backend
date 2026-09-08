package com.migrator.app.repo.profile;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.profile.MigrationProfile;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface MigrationProfileRepository extends GenericRepo<MigrationProfile, Long> {

    @Query(value = "select * from migration_profiles where id = ?1 and is_active = true for update", nativeQuery = true)
    Optional<MigrationProfile> lockById(Long id);

    /**
     * Codes are unique per project. Deliberately reaches soft-deleted rows too - the unique
     * constraint covers them, so a reused code would otherwise fail at the database instead of
     * with a message that says what happened.
     */
    @Query(value = "select * from migration_profiles p where p.project_id = ?1 and p.code = ?2",
            nativeQuery = true)
    Optional<MigrationProfile> findByProjectAndCode(Long projectId, String code);

    @Query(value = """
            select * from migration_profiles p
            where p.project_id = ?1 and p.name ilike ?2 and p.is_active = true
    """, nativeQuery = true)
    Optional<MigrationProfile> findActiveByProjectAndName(Long projectId, String name);

    /** Hard delete when the owning project goes; its mappings are cleared alongside. */
    @Modifying
    @Query(value = "delete from migration_profiles where project_id = ?1", nativeQuery = true)
    void deleteAllByProject(Long projectId);
}
