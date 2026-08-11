package com.migrator.app.dto.req.account;

import com.migrator.app.core.dto.req.SearchFilter;
import lombok.Getter;
import lombok.Setter;

/**
 * User list input. Extends the shared {@link SearchFilter} rather than re-declaring page/size/search
 * (BACKEND_PROJECT_PATTERN.md §5) - it only adds the one genuinely new filter.
 */
@Getter
@Setter
public class UserFilterReq extends SearchFilter {

    /** null returns both active and inactive users. */
    private Boolean isActive;
}
