package com.johnson.habit.controller;

import com.johnson.habit.dto.notification.PushEndpoint;
import com.johnson.habit.auth.util.ClientDate;
import com.johnson.habit.dto.notification.NotificationListDTO;
import com.johnson.habit.dto.notification.NotificationPreferencesDTO;
import com.johnson.habit.dto.notification.PushSubscriptionRequest;
import com.johnson.habit.repository.UserRepository;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.service.notification.NotificationService;
import com.johnson.habit.service.notification.PushDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    private final NotificationService notifications;
    private final PushDispatcher dispatcher;
    private final UserRepository users;

    @GetMapping
    public ResponseEntity<SuccessResponse<NotificationListDTO>> list(Authentication auth, HttpServletRequest request) {
        return ResponseEntity.ok(notifications.list(auth.getName(), ClientDate.zone(request)));
    }

    @PutMapping("/read")
    public ResponseEntity<SuccessResponse<Void>> markAllRead(Authentication auth) {
        return ResponseEntity.ok(notifications.markAllRead(auth.getName()));
    }

    @GetMapping("/preferences")
    public ResponseEntity<SuccessResponse<NotificationPreferencesDTO>> getPreferences(Authentication auth, HttpServletRequest request) {
        return ResponseEntity.ok(notifications.getPreferences(auth.getName(), ClientDate.zone(request)));
    }

    @PutMapping("/preferences")
    public ResponseEntity<SuccessResponse<NotificationPreferencesDTO>> savePreferences(
            Authentication auth, HttpServletRequest request, @Valid @RequestBody NotificationPreferencesDTO preferences) {
        return ResponseEntity.ok(notifications.savePreferences(auth.getName(), preferences, ClientDate.zone(request)));
    }

    @PostMapping("/push-subscriptions")
    public ResponseEntity<SuccessResponse<Void>> subscribe(Authentication auth, @Valid @RequestBody PushSubscriptionRequest request) {
        return ResponseEntity.ok(notifications.subscribe(auth.getName(), request));
    }

    @DeleteMapping("/push-subscriptions")
    public ResponseEntity<SuccessResponse<Void>> unsubscribe(Authentication auth, @Valid @RequestBody PushEndpoint request) {
        return ResponseEntity.ok(notifications.unsubscribe(auth.getName(), request.endpoint()));
    }

    /** Sends a test message to one browser now and answers whether its push service accepted it. */
    @PostMapping("/push-subscriptions/test")
    public ResponseEntity<SuccessResponse<Boolean>> test(Authentication auth, @Valid @RequestBody PushEndpoint request) {
        return ResponseEntity.ok(SuccessResponse.ok("Test finished",
                dispatcher.sendTest(users.findByUsername(auth.getName()), request.endpoint())));
    }
}
