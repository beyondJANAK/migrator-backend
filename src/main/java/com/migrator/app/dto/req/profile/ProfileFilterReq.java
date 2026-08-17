package com.migrator.app.dto.req.profile;

import com.migrator.app.core.dto.req.SearchFilter;
import com.migrator.app.enums.profile.ProfileStatus;
import lombok.Getter;
import lombok.Setter;

/** List filter for a project's migration profiles. */
@Getter
@Setter
public class ProfileFilterReq extends SearchFilter {

    /** null = every status. */
    private ProfileStatus status;

    /** null = profiles against any connection; set to find what a given database feeds. */
    private Long connectionId;
}
