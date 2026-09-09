package com.migrator.app.dto.res.profile;

import com.migrator.app.enums.profile.KeyStrategy;
import com.migrator.app.enums.profile.ProfileStatus;
import com.migrator.app.enums.profile.SourceKind;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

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

    private boolean destinationProduction;

    private ProfileStatus status;

    private int version;

    private KeyStrategy keyStrategy;

    private int batchSize;

    private int maxRetries;

    private int retryDelaySeconds;

    /** Table mappings on the profile, and how many of those a run would actually touch. */
    private long tableCount;

    private long includedTableCount;
}
