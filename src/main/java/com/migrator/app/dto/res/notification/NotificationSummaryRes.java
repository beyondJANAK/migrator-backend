package com.migrator.app.dto.res.notification;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * What the bell needs, in one request (Project_Requirement.md §21).
 *
 * <p>The badge count and the few items behind it, together. They are rendered by the same component
 * at the same moment and served separately they would disagree — a badge reading three above a
 * dropdown listing four is the kind of small wrongness that makes people stop trusting the whole
 * control.</p>
 *
 * <p>This is polled and pushed to on every screen in the application, so it stays deliberately
 * small: a handful of items, never a page of them. The full list is its own screen.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class NotificationSummaryRes {

    private long unread;

    /** The most recent few, read or not — a bell that hid read items would look empty after a click. */
    private List<NotificationRes> latest;
}
