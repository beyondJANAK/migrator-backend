package com.migrator.app.repo.console;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.console.QueryTab;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface QueryTabRepository extends GenericRepo<QueryTab, Long> {

    /** A user's own tabs in one project, in tab-bar order. Tabs are never visible to anyone else. */
    @Query(value = """
            select * from query_tabs t
            where t.user_id = ?1 and t.project_id = ?2 and t.is_active = true
            order by t.display_order, t.id
    """, nativeQuery = true)
    List<QueryTab> findByUserAndProject(Long userId, Long projectId);

    @Query(value = """
            select count(*) from query_tabs t
            where t.user_id = ?1 and t.project_id = ?2 and t.is_active = true
    """, nativeQuery = true)
    long countByUserAndProject(Long userId, Long projectId);

    /**
     * Hard delete when the owning project goes; a tab has no meaning without it.
     *
     * <p>There is deliberately no equivalent for a deleted <i>connection</i>. A tab that points at
     * one that has gone simply opens with no connection selected - the console resolves the id
     * against the project's live connections every time it loads, so a dangling id is already
     * handled, and the tab keeps its text either way. The query is the user's work; it outlives the
     * database it happened to be written against.</p>
     */
    @Modifying
    @Query(value = "delete from query_tabs where project_id = ?1", nativeQuery = true)
    void deleteAllByProject(Long projectId);
}
