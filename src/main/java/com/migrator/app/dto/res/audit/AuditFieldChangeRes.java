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
public class AuditFieldChangeRes {

    private String field;

    /** Null on an insert — there was nothing there before. */
    private String oldValue;

    /** Null on a delete. */
    private String newValue;
}
