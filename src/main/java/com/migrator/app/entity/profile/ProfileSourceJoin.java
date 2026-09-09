package com.migrator.app.entity.profile;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.profile.SourceJoinType;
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
@Table(name = "profile_source_joins")
@AllArgsConstructor
@NoArgsConstructor
public class ProfileSourceJoin extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "profile_source_join_seq_gen", sequenceName = "profile_source_join_seq", allocationSize = 1)
    @GeneratedValue(generator = "profile_source_join_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    /** The table mapping whose source this widens. */
    @Column(name = "table_mapping_id", nullable = false)
    private Long tableMappingId;

    /** Denormalized so a profile's joins can be loaded and cleared in one query. */
    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    @Column(name = "join_type", nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private SourceJoinType joinType = SourceJoinType.LEFT;

    @Column(name = "join_schema", length = 128)
    private String joinSchema;

    @Column(name = "join_table", nullable = false, length = 128)
    private String joinTable;

    /** How column mappings name this table's columns: {@code alias.column}. Unique per mapping. */
    @Column(name = "alias", nullable = false, length = 60)
    private String alias;

    /**
     * The columns being matched, written {@code baseColumn = joinColumn} and comma-separated when
     * the join needs more than one pair. Kept as text rather than as a child table for the same
     * reason a transformation's arguments are: the pairs have no identity of their own, they are
     * always read together, and a table of two-column rows would be a join to describe a join.
     */
    @Column(name = "join_on", nullable = false, length = 1000)
    private String joinOn;

    /** Position among this mapping's joins, so a three-table composition reads in a fixed order. */
    @Column(name = "execution_order", nullable = false)
    @Builder.Default
    private int executionOrder = 0;
}
