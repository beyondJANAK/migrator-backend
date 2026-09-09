package com.migrator.app.dto.res.audit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AuditLogDetailRes {

    private AuditLogRes entry;

    private List<AuditFieldChangeRes> changes;

    private String snapshot;
}
