package com.migrator.app.dto.res.project;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One flat {@code project_members} row joined to its user and environment. A member assigned to
 * several environments produces several rows; the service groups them, which keeps the query a
 * plain join instead of an aggregate the driver would have to unpack.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ProjectMemberRow {

    private Long userId;

    private String username;

    private String email;

    /** null for a whole-project assignment. */
    private Long environmentId;

    private String environmentName;
}
