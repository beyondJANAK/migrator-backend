package com.migrator.app.common.utils.handler;

import com.github.pagehelper.PageInfo;
import com.migrator.app.common.dto.res.PaginatedRes;
import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Adapts Spring Data {@link Page} (JPA) and PageHelper {@link PageInfo} (MyBatis raw SQL
 * lists) into the shared {@link PaginatedRes} envelope.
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

    public static <T> PaginatedRes<T> getPaginatedData(List<T> records, PageInfo<T> pageInfo) {
        return PaginatedRes.<T>builder()
                .content(records)
                .page(pageInfo.getPageNum())
                .size(pageInfo.getPageSize())
                .totalElements(pageInfo.getTotal())
                .totalPages(pageInfo.getPages())
                .build();
    }
}
