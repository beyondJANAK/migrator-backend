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
