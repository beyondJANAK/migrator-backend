package com.migrator.app.dto.res.profile;

import com.migrator.app.enums.profile.ProfileStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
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

    private Long sourceConnectionId;

    private String sourceConnectionName;

    private String sourceEnvironmentName;

    private Long destinationConnectionId;

    private String destinationConnectionName;

    private String destinationEnvironmentName;

    private ProfileStatus status;

    private int version;

    private int batchSize;

    private int maxRetries;

    private int retryDelaySeconds;

    /** Table mappings on the profile, and how many of those a run would actually touch. */
    private long tableCount;

    private long includedTableCount;
}
