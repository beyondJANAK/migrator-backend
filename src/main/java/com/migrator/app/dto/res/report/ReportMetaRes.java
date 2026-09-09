package com.migrator.app.dto.res.report;

import com.migrator.app.dto.res.settings.SystemBrandRes;
import com.migrator.app.enums.report.ReportType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ReportMetaRes {

    private ReportType type;

    private String title;

    private Long runId;

    private Long projectId;

    private String projectName;

    private String profileName;

    private int profileVersion;

    private String sourceName;

    private String destinationName;

    private boolean destinationProduction;

    private LocalDateTime runStartedAt;

    private LocalDateTime runFinishedAt;

    private String runStatus;

    private String startedByName;

    private LocalDateTime generatedAt;

    private String generatedByName;

    private SystemBrandRes system;
}
