package com.migrator.app.dto.req.notification;

import com.migrator.app.core.dto.req.SearchFilter;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class NotificationFilterReq extends SearchFilter {

    private boolean unreadOnly = false;

    /** One severity, or null for all — "just show me the failures" is the whole point of it. */
    private String severity;
}
