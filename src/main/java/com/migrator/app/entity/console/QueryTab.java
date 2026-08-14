package com.migrator.app.entity.console;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One editor tab in a user's SQL console, and the text they left in it.
 *
 * <p>The whole point of this table is that a half-written query is worth keeping. People build a
 * query over days, leave it mid-thought, and come back to it - so the console's tabs live in the
 * database rather than in browser storage, and survive a restart of the app, a different machine,
 * and a cleared cache.</p>
 *
 * <p>A tab belongs to one user and is private to them: it is a scratchpad, not shared content, and
 * two people working the same project keep separate tabs. It also remembers the
 * {@link #connectionId} it was last pointed at, so reopening the console puts every tab back on the
 * database it was written against - running a query against the wrong environment is precisely the
 * accident this feature could otherwise cause.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "query_tabs")
@AllArgsConstructor
@NoArgsConstructor
public class QueryTab extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "query_tab_seq_gen", sequenceName = "query_tab_seq", allocationSize = 1)
    @GeneratedValue(generator = "query_tab_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    /** Owner. Tabs are private, so this is also the only visibility rule the table needs. */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** The connection the tab is pointed at; null while the user has not chosen one yet. */
    @Column(name = "connection_id")
    private Long connectionId;

    @Column(name = "title", nullable = false, length = 100)
    private String title;

    /**
     * The editor's contents, verbatim. Unbounded on purpose - a console script is prose, and a
     * length limit here would silently truncate someone's work.
     */
    @Column(name = "content", columnDefinition = "text")
    private String content;

    /** Left-to-right position in the tab bar. */
    @Column(name = "display_order", nullable = false)
    @Builder.Default
    private int displayOrder = 0;
}
