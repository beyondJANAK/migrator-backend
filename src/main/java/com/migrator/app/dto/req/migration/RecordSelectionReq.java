package com.migrator.app.dto.req.migration;

import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class RecordSelectionReq {

    private List<Long> recordIds;

    /** Required when discarding: a queue that shrinks without a reason is a queue nobody trusts. */
    private String reason;
}
