package com.migrator.app.dto.req.notification;

import com.migrator.app.core.dto.req.SearchFilter;
import lombok.Getter;
import lombok.Setter;

/**
 * The notification list's filters (Project_Requirement.md §21).
 *
 * <p>Deliberately thin. There is no {@code userId} here and there never will be — whose
 * notifications these are is answered from the session, not from the request body, or the filter
 * would be a way of reading somebody else's by changing one number.</p>
 */
@Getter
@Setter
public class NotificationFilterReq extends SearchFilter {

    /**
     * Only the ones not yet seen.
     *
     * <p>Off by default. A list that hides what you have just read appears to have deleted it, and
     * the first thing anybody does on this screen is read something.</p>
     */
    private boolean unreadOnly = false;

    /** One severity, or null for all — "just show me the failures" is the whole point of it. */
    private String severity;
}
