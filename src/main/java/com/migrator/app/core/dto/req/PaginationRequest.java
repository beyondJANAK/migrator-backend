package com.migrator.app.core.dto.req;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/**
 * Shared pagination input. {@code page} is 1-based from the client;
 * {@link #getPage()} converts to 0-based for Spring Data / raw offsets, while
 * {@link #getPagination()} hands MyBatis its 1-based {@code Page<T>}.
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class PaginationRequest extends DateRangeFilter {

    /**
     * 1-based from the client.
     *
     * <p>Defaults to <b>1</b>, not 0, and the difference is not cosmetic: the constraint below
     * requires at least 1, so a default of 0 made every subclass of this class invalid unless the
     * caller explicitly sent a page. That is fine for a paged list, where the table component always
     * does - and a trap for any endpoint that reuses a filter DTO for something that is not paged,
     * which fails validation on a field it does not use. The history statistics endpoint is exactly
     * that case, and it is unlikely to be the last.</p>
     *
     * <p>Nothing changes for existing callers: {@link #getPage()} maps both 0 and 1 to offset 0.</p>
     */
    @Min(value = 1, message = "page.notnull")
    private int page = 1;

    @Min(value = 1, message = "row.notnull")
    private int size = 10;

    private Integer offset;
    private Integer limit;
    private Pageable pageable;

    public int getPage() {
        if (page == 0)
            return page;
        return page - 1;
    }

    public <T> Page<T> getPagination() {
        return new Page<>(page, size);
    }

    public Integer getOffset() {
        return getPage() * size;
    }

    public Integer getLimit() {
        return size;
    }

    public Pageable getPageable() {
        return PageRequest.of(getPage(), getSize());
    }
}
