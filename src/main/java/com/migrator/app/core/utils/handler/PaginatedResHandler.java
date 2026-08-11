package com.migrator.app.core.utils.handler;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.migrator.app.core.dto.res.PaginatedRes;
import org.springframework.data.domain.Page;

/**
 * Adapts Spring Data {@link Page} (JPA) and MyBatis {@link IPage} (raw SQL lists) into the shared
 * {@link PaginatedRes} envelope, so both persistence paths return the same shape to clients.
 */
public class PaginatedResHandler {

    public static <T> PaginatedRes<T> getPaginatedData(Page<T> page) {
        return PaginatedRes.<T>builder()
                .content(page.getContent())
                .page(page.getNumber() + 1)
                .size(page.getNumberOfElements())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .build();
    }

    public static <T> PaginatedRes<T> getPaginatedData(IPage<T> page) {
        return PaginatedRes.<T>builder()
                .content(page.getRecords())
                .page((int) page.getCurrent())
                .size((int) page.getSize())
                .totalElements(page.getTotal())
                .totalPages((int) page.getPages())
                .build();
    }
}
