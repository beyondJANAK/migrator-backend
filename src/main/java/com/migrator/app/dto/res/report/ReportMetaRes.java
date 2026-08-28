package com.migrator.app.dto.res.report;

import com.migrator.app.dto.res.settings.SystemBrandRes;
import com.migrator.app.enums.report.ReportType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * The header every report carries (Project_Requirement.md §18).
 *
 * <p>Shared so a printed report can always answer "what is this, which run, and when was it
 * produced" without each report type inventing its own version of that. A report that is attached to
 * a change record months later has to be self-describing; a page of numbers with no provenance is
 * worth nothing at the moment somebody needs it.</p>
 *
 * <p>{@code generatedAt} is when the report was <b>run</b>, not when the migration was. The two are
 * routinely weeks apart and confusing them is how a stale printout gets treated as current.</p>
 */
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

    /**
     * The system's identity, text only — the letterhead.
     *
     * <p>On the report rather than fetched separately by whatever is rendering it, so the
     * spreadsheet the server writes and the PDF the browser builds print the same details. The logo
     * is not here — a report is fetched once per tab, and embedding a base64 image in each would
     * send it five times to draw it once.</p>
     */
    private SystemBrandRes system;
}
