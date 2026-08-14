package com.migrator.app.repo.console;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.console.QueryHistory;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface QueryHistoryRepository extends GenericRepo<QueryHistory, Long> {

    /**
     * Hard delete when the project goes. Reads are paged through the MyBatis mapper, not here -
     * history is a list screen, and the pattern keeps list queries out of the JPA repository.
     */
    @Modifying
    @Query(value = "delete from query_history where project_id = ?1", nativeQuery = true)
    void deleteAllByProject(Long projectId);
}
