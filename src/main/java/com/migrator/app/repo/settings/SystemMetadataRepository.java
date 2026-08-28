package com.migrator.app.repo.settings;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.settings.SystemMetadata;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface SystemMetadataRepository extends GenericRepo<SystemMetadata, Long> {

    /**
     * The one row, if it exists.
     *
     * <p>{@code order by id} and {@code limit 1} rather than trusting there to be exactly one: the
     * singleton is a rule the service keeps, not one the schema enforces, and a query that returned
     * two rows would throw here rather than on the screen that needed a name.</p>
     */
    @Query(value = """
            select * from system_metadata m
            where m.is_active = true
            order by m.id
            limit 1
    """, nativeQuery = true)
    Optional<SystemMetadata> findCurrent();
}
