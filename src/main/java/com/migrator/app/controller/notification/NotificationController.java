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

@RestController
@RequiredArgsConstructor
@RequestMapping(ApiConstants.Notification.NOTIFICATIONS_URL)
public class NotificationController extends BaseController {

    private final NotificationService notificationService;

    @GetMapping(ApiConstants.Notification.UNREAD_COUNT)
    public ResponseEntity<GlobalApiRes<?>> unreadCount() {
        return ResponseEntity.ok(successResponse(notificationService.unreadCount(), Message.SUCCESS, "Unread count fetched"));
    }

    @GetMapping(ApiConstants.Notification.LATEST)
    public ResponseEntity<GlobalApiRes<?>> latest() {
        return ResponseEntity.ok(successResponse(notificationService.latest(), Message.SUCCESS, "Latest notifications fetched"));
    }

    /** The full list. POST like every other paged list in the application. */
    @PostMapping(GlobalApiConstants.Generic.PAGE)
    public ResponseEntity<GlobalApiRes<?>> list(@Valid @RequestBody GlobalApiReq<NotificationFilterReq> request) {
        return ResponseEntity.ok(
                successResponse(
                        notificationService.list(request.getData()),
                        Message.SUCCESS, "Notifications fetched"));
    }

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
