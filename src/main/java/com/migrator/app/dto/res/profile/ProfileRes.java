package com.migrator.app.dto.res.profile;

import com.migrator.app.enums.profile.KeyStrategy;
import com.migrator.app.enums.profile.ProfileStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import com.migrator.app.enums.profile.SourceKind;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One profile row for the list.
 *
 * <p>The connection <b>names</b> travel with it, resolved by a left join: a profile whose source
 * connection has since been deleted still lists, with a null name, rather than vanishing. Silently
 * hiding it would leave the user wondering where their configuration went, when what actually
 * happened is that something it depended on was removed.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ProfileRes {

    private Long id;

    private Long projectId;

    private String code;

    private String name;

    private String description;

    private SourceKind sourceKind;

    private Long sourceConnectionId;

    private Long excelSourceId;

    /** The workbook's file name, for an Excel profile. Null for a database one. */
    private String excelFileName;

    private String sourceConnectionName;

    private String sourceEnvironmentName;

    private Long destinationConnectionId;

    private String destinationConnectionName;

    private String destinationEnvironmentName;

    /**
     * True when the destination's environment is marked production (§23).
     *
     * <p>On the profile rather than looked up by the screen, because the screen needs it to decide
     * whether starting a run has to be acknowledged - and a control that asked for confirmation
     * only sometimes, based on a second fetch that might not have arrived, would ask inconsistently.</p>
     */
    private boolean destinationProduction;

    private ProfileStatus status;

    private int version;

    /** The profile-wide default a table mapping falls back to (docs/RELATIONSHIPS.md §7). */
    private KeyStrategy keyStrategy;

    private int batchSize;

    private int maxRetries;

    private int retryDelaySeconds;

    /** Table mappings on the profile, and how many of those a run would actually touch. */
    private long tableCount;

    private long includedTableCount;
}
