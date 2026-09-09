package com.migrator.app.dto.req.account;

import com.migrator.app.core.dto.req.SearchFilter;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UserFilterReq extends SearchFilter {

    /** null returns both active and inactive users. */
    private Boolean isActive;
}
