package com.migrator.app.entity.console;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.console.StatementKind;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
 * A statement that was run through the console, kept whether it succeeded or failed.
 *
 * <p>Two jobs. The everyday one is recall: the query that worked last Tuesday is worth getting
 * back without rewriting it. The other is accountability - this table is the record of who ran
 * what against a production database, which is the obvious question the moment a console exists at
 * all. That is why a failed statement is recorded too: an attempted DROP is exactly as interesting
 * as a successful one.</p>
 *
 * <p>Rows are written per <em>statement</em>, not per execution, so a script of five statements
 * leaves five rows. Each one carries its own outcome, because the third can fail while the first
 * two already committed.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "query_history")
@AllArgsConstructor
@NoArgsConstructor
public class QueryHistory extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "query_history_seq_gen", sequenceName = "query_history_seq", allocationSize = 1)
    @GeneratedValue(generator = "query_history_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "connection_id", nullable = false)
    private Long connectionId;

    /** Denormalized so history stays readable after the connection row is edited or deleted. */
    @Column(name = "connection_name", length = 100)
    private String connectionName;

    @Column(name = "statement_sql", columnDefinition = "text")
    private String statementSql;

    @Column(name = "kind", nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    private StatementKind kind;

    @Column(name = "succeeded", nullable = false)
    private boolean succeeded;

    /** Rows returned for a read, rows affected for a write; null when the statement failed. */
    @Column(name = "row_count")
    private Integer rowCount;

    @Column(name = "elapsed_ms", nullable = false)
    private long elapsedMs;

    /** The database's own message when it refused - null on success. */
    @Column(name = "error_message", length = 1000)
    private String errorMessage;
}
