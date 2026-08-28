package com.migrator.app.enums.report;

import lombok.Getter;

/**
 * How a report leaves the platform (Project_Requirement.md §18).
 *
 * <p>Excel for the reports somebody will work in - filter, sort, paste into a mail. PDF for the ones
 * that get attached to a change record and must look the same in a year. The same report data
 * produces both; the format decides only how it is written out.</p>
 */
@Getter
public enum ReportFormat {

    EXCEL("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),

    PDF("pdf", "application/pdf");

    private final String extension;
    private final String contentType;

    ReportFormat(String extension, String contentType) {
        this.extension = extension;
        this.contentType = contentType;
    }

}
