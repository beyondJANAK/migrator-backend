package com.migrator.app.common.dto.req;

import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/**
 * Shared pagination input. {@code page} is 1-based from the client; {@link #getPage()}
 * converts to 0-based for Spring Data. {@link #getOffset()}/{@link #getLimit()} feed raw
 * MyBatis LIMIT/OFFSET SQL (this project uses plain mybatis-spring-boot-starter + PageHelper,
 * not mybatis-plus, so there is no Page<T> parameter type to hand to mappers directly -
 * see the pom.xml comment on pagehelper-spring-boot-starter).
 */
@Getter
@Setter
public class PaginationRequest extends DateRangeFilter {

    @Min(value = 1, message = "page.notnull")
    private int page = 1;

    @Min(value = 1, message = "row.notnull")
    private int size = 10;

    public int getPage() {
        if (page <= 0) return 0;
        return page - 1;
    }

    public Integer getOffset() {
        return getPage() * size;
    }

    public Integer getLimit() {
        return size;
    }

    public Pageable getPageable() {
        return PageRequest.of(getPage(), size);
    }
}
