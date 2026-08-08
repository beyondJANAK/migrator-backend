package com.migrator.app.common.dto.req;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SearchFilter extends PaginationRequest {
    private String searchValue;

    /** Never null - SQL relies on {@code #{searchValue} = '' or ...}. */
    public String getSearchValue() {
        return searchValue != null ? searchValue : "";
    }
}
