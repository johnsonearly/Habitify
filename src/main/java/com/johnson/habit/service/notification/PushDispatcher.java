package com.johnson.habit.service.notification;

import com.johnson.habit.entity.Notification;
import com.johnson.habit.entity.PushSubscription;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.entity.enums.EventType;
import com.johnson.habit.entity.enums.NotificationType;
import com.johnson.habit.entity.enums.PushState;
import com.johnson.habit.repository.NotificationRepository;
import com.johnson.habit.repository.PushSubscriptionRepository;
import com.johnson.habit.service.EventLog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/** Sends waiting browser messages. Each is claimed first, so it goes out at most once per browser. */
@Component
@RequiredArgsConstructor
@Slf4j
public class PushDispatcher {
    private static final int MAX_ATTEMPTS = 3;
    /** Later than this it would be noise. The notification is still in the app. */
    private static final Duration TOO_LATE = Duration.ofMinutes(30);
    private static final Duration SETTLING_IN = Duration.ofMinutes(10);

    private final NotificationRepository notifications;
    private final PushSubscriptionRepository subscriptions;
    private final PushSender sender;
    private final EventLog events;
    private final ObjectMapper json;

    public void sendPending(Instant now) {
        for (Notification notification : notifications.findPendingPush()) {
            if (notifications.claimPush(notification.getId()) == 0) continue; // someone else has it
            PushState result = notification.getCreatedAt().isBefore(now.minus(TOO_LATE)) ? PushState.FAILED : send(notification);
            notifications.finishPush(notification.getId(), result, result == PushState.SENT ? Instant.now() : null);
            if (result == PushState.SENT && notification.getType() == NotificationType.HABIT_REMINDER) {
                events.record(notification.getUser().getId(), EventType.REMINDER_PUSHED, notification.getHabitId());
            }
        }
    }

    /** Whether this browser's push service took a test message. */
    public boolean sendTest(UserEntity user, String endpoint) {
        String payload = payload("test", "Notifications are working", "This is what a reminder will look like.", "/settings");
        return subscriptions.findAllByUserId(user.getId()).stream()
                .filter(subscription -> subscription.getEndpoint().equals(endpoint))
                .anyMatch(subscription -> deliver(subscription, payload) == PushSender.Result.ACCEPTED);
    }

    private PushState send(Notification notification) {
        String payload = payload(notification.getId().toString(), notification.getTitle(), notification.getBody(), notification.getLink());
        boolean accepted = false;
        boolean retry = false;
        for (PushSubscription subscription : subscriptions.findAllByUserId(notification.getUser().getId())) {
            PushSender.Result result = deliver(subscription, payload);
            accepted |= result == PushSender.Result.ACCEPTED;
            retry |= result == PushSender.Result.TRY_LATER;
        }
        if (accepted) return PushState.SENT; // never again, or that browser would show it twice
        return retry && notification.getPushAttempts() + 1 < MAX_ATTEMPTS ? PushState.PENDING : PushState.FAILED;
    }

    private PushSender.Result deliver(PushSubscription subscription, String payload) {
        PushSender.Result result = sender.send(subscription, payload);
        if (result != PushSender.Result.GONE) return result;
        // Push services sometimes say "gone" about a browser that only just signed up, and accept it moments later.
        if (subscription.getCreatedAt().isAfter(Instant.now().minus(SETTLING_IN))) return PushSender.Result.TRY_LATER;
        subscriptions.delete(subscription);
        return result;
    }

    private String payload(String tag, String title, String body, String link) {
        return json.writeValueAsString(Map.of("tag", tag, "title", title, "body", body == null ? "" : body, "link", link));
    }
}
