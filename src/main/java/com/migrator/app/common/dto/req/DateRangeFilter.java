package com.migrator.app.common.dto.req;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

@Getter
@Setter
public class DateRangeFilter {
    private LocalDate fromDate;
    private LocalDate toDate;

    /** Inclusive upper bound for BETWEEN-style SQL filters. */
    public LocalDate getToDate() {
        return toDate != null ? toDate.plusDays(1) : null;
    }
}
