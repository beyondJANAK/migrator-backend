package com.migrator.app.entity.profile;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import com.migrator.app.enums.profile.LookupMissingAction;
import com.migrator.app.enums.profile.ResolveVia;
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
 * How a foreign key gets resolved (Project_Requirement.md §11).
 *
 * <p>The problem this solves is the ordinary one in any migration: the source row says
 * {@code country_code = 'NP'} and the destination wants {@code country_id = 42}. So the rule says
 * which destination table to search, which column to match the source value against - <b>any</b>
 * unique column, not only the key - and which column to bring back, which is almost always the
 * primary key.</p>
 *
 * <p>One rule per column mapping, and only for {@code LOOKUP} mappings. It lives beside the mapping
 * rather than inside it because it is six more fields that would be null on every other row, and
 * because {@link #onMissing} is a real decision with five defensible answers rather than a flag.</p>
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "profile_lookup_rules")
@AllArgsConstructor
@NoArgsConstructor
public class ProfileLookupRule extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "profile_lookup_rule_seq_gen",
            sequenceName = "profile_lookup_rule_seq", allocationSize = 1)
    @GeneratedValue(generator = "profile_lookup_rule_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    /** The column mapping this completes. At most one active rule per mapping. */
    @Column(name = "column_mapping_id", nullable = false)
    private Long columnMappingId;

    /** Denormalized so a profile's rules can be counted and cleared in one query. */
    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    /**
     * Which of the two mechanisms answers this (docs/RELATIONSHIPS.md §3). The three columns below
     * describe a destination query and are null for an identity-map lookup, which needs only
     * {@link #sourceEntity} - so none of them can be NOT NULL any more.
     */
    @Column(name = "resolve_via", nullable = false, length = 25)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private ResolveVia resolveVia = ResolveVia.DESTINATION_QUERY;

    /**
     * Which {@code logicalEntity} to resolve against, for {@link ResolveVia#IDENTITY_MAP}. The
     * entity has to be declared by a table mapping in the same profile; nothing else in the run
     * knows what business key to hash.
     */
    @Column(name = "source_entity", length = 100)
    private String sourceEntity;

    @Column(name = "lookup_schema", length = 128)
    private String lookupSchema;

    /** The destination table searched. Null for an identity-map lookup. */
    @Column(name = "lookup_table", length = 128)
    private String lookupTable;

    /** §11 "Map by any unique column" - what the source value is compared against. */
    @Column(name = "match_column", length = 128)
    private String matchColumn;

    /** §11 "Return primary key" - what is written into the destination column. */
    @Column(name = "return_column", length = 128)
    private String returnColumn;

    /** What to do when nothing matches - all five of §11's options. */
    @Column(name = "on_missing", nullable = false, length = 25)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private LookupMissingAction onMissing = LookupMissingAction.FAIL_ROW;

    /** Used only when {@link #onMissing} is USE_DEFAULT. */
    @Column(name = "default_value", columnDefinition = "text")
    private String defaultValue;

    /**
     * Keep resolved values in memory for the run. Almost always right - a lookup table is small and
     * a million rows would otherwise mean a million queries - but wrong if the same run is also
     * writing to the table being looked up, where a stale hit would be worse than a slow one.
     */
    @Column(name = "cache_results", nullable = false)
    @Builder.Default
    private boolean cacheResults = true;
}
