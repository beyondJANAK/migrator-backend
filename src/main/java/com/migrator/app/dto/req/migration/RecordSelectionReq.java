package com.migrator.app.dto.req.migration;

import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * A set of failed records to act on, for retry, discard and reopen.
 *
 * <p>An empty or absent list means <b>every open record in the run</b>, which is what "Retry all"
 * sends. Deliberately the same request shape for both, so the endpoint has one meaning rather than
 * two: the bound on how many a retry will take is enforced by the service either way.</p>
 */
@Getter
@Setter
public class RecordSelectionReq {

    private List<Long> recordIds;

    /** Required when discarding: a queue that shrinks without a reason is a queue nobody trusts. */
    private String reason;
}
