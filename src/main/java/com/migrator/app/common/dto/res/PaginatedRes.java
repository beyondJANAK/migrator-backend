package com.migrator.app.common.dto.res;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.util.List;

@Setter
@Getter
@Builder
@ToString
@AllArgsConstructor
@NoArgsConstructor
public class PaginatedRes<T> {
    private List<T> content;
    private int page;
    private int size;
    private int totalPages;
    private long totalElements;
}
