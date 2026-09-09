package com.migrator.app.dto.res.audit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AuditOptionRes {

    /** The value the filter sends back. */
    private String id;

    /** What the reader sees — a username where one resolves, the raw value otherwise. */
    private String name;
}
