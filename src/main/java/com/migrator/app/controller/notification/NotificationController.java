package com.migrator.app.controller.notification;

import com.migrator.app.constants.ApiConstants;
import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.constants.GlobalApiConstants;
import com.migrator.app.core.dto.req.GlobalApiReq;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.dto.req.notification.NotificationFilterReq;
import com.migrator.app.service.notification.NotificationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * A user's own notifications (Project_Requirement.md §21).
 *
 * <h3>Why there is no {@code @RequiresPermission} in this file</h3>
 * <p>Every other controller here gates on a module grant. These endpoints deliberately do not, and
 * the reason is what a notification <em>is</em>: an addressed message, already naming exactly one
 * recipient. The only question left is whether the caller is that person, and that is answered from
 * the session inside the service — on every method, without exception.</p>
 *
 * <p>A {@code NOTIFICATIONS:VIEW} grant would mean an administrator could revoke somebody's ability
 * to be told that their own migration failed. That is not a permission anybody should be able to
 * grant, so the module does not exist rather than existing and always being granted.</p>
 *
 * <p>Authentication is still required — these routes sit behind the same filter chain as everything
 * else. Ungated is not unauthenticated.</p>
 */
@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Notification.NOTIFICATIONS_URL)
public class NotificationController extends BaseController {

    private final NotificationService notificationService;

    /**
     * The bell: unread count and the most recent few, together.
     *
     * <p>GET, and the only endpoint here polled from every screen in the application — so it stays
     * small on purpose. The full list is the POST below.</p>
     */
    @GetMapping(ApiConstants.Notification.SUMMARY)
    public ResponseEntity<GlobalApiRes<?>> summary() {
        return ResponseEntity.ok(
                successResponse(
                        notificationService.summary(),
                        Message.SUCCESS, "Notifications fetched"));
    }

    /** The full list. POST like every other paged list in the application. */
    @PostMapping(GlobalApiConstants.Generic.PAGE)
    public ResponseEntity<GlobalApiRes<?>> list(@Valid @RequestBody GlobalApiReq<NotificationFilterReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        notificationService.list(request.getData()),
                        Message.SUCCESS, "Notifications fetched"));
    }

    /**
     * Marks the given notifications read.
     *
     * <p>A list rather than one id per request: opening the bell marks everything it just showed,
     * and eight requests to say "I looked at the dropdown" is eight round trips for one gesture.</p>
     */
    @PostMapping(ApiConstants.Notification.READ)
    public ResponseEntity<GlobalApiRes<?>> markRead(@RequestBody GlobalApiReq<List<Long>> request) {
        return ResponseEntity.ok(
                successResponse(
                        notificationService.markRead(request.getData()),
                        Message.SUCCESS, "Marked as read"));
    }

    @PostMapping(ApiConstants.Notification.READ_ALL)
    public ResponseEntity<GlobalApiRes<?>> markAllRead() {
        return ResponseEntity.ok(
                successResponse(
                        notificationService.markAllRead(),
                        Message.SUCCESS, "All marked as read"));
    }

    /** Dismisses one — the soft delete, so the record that the user was told survives. */
    @PostMapping(ApiConstants.Notification.DISMISS)
    public ResponseEntity<GlobalApiRes<?>> dismiss(@PathVariable Long id) {
        notificationService.dismiss(id);
        return ResponseEntity.ok(
                successResponse(
                        null,
                        Message.SUCCESS, "Dismissed"));
    }
}
