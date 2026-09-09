package com.migrator.app.repo.settings;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.settings.SystemMetadata;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface SystemMetadataRepository extends GenericRepo<SystemMetadata, Long> {

    @Query(value = """
            select * from system_metadata m
            where m.is_active = true
            order by m.id
            limit 1
    """, nativeQuery = true)
    Optional<SystemMetadata> findCurrent();
}
