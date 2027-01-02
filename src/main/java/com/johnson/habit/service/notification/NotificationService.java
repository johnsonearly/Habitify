package com.johnson.habit.service.notification;

import com.johnson.habit.dto.notification.*;
import com.johnson.habit.entity.*;
import com.johnson.habit.entity.enums.EventType;
import com.johnson.habit.entity.enums.NotificationType;
import com.johnson.habit.entity.enums.PushState;
import com.johnson.habit.repository.*;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.response.exception.ApiException;
import com.johnson.habit.service.EventLog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/** Creates notifications the user asked for, once each, and shows them in the app. */
@Service
@RequiredArgsConstructor
@Transactional
public class NotificationService {
    private final NotificationRepository notifications;
    private final NotificationPreferenceRepository preferences;
    private final PushSubscriptionRepository subscriptions;
    private final UserRepository users;
    private final PushSender push;
    private final EventLog events;

    /** What a notification says and where it leads. {@code key} names the thing it is about. */
    public record Message(NotificationType type, String key, String title, String body, String link, UUID habitId) {
    }

    /**
     * Records the notification unless the user turned this kind off or already has one with the same key.
     * The browser message is sent afterwards by PushDispatcher, and only outside quiet hours.
     */
    public boolean notify(UserEntity user, Message message, Instant now) {
        NotificationPreference wanted = preferences.findByUserUsername(user.getUsername()).orElse(null);
        if (wanted == null || !wanted.allows(message.type())) return false;
        if (notifications.existsByUserIdAndDedupeKey(user.getId(), message.key())) return false;

        Notification notification = new Notification();
        notification.setUser(user);
        notification.setType(message.type());
        notification.setDedupeKey(message.key());
        notification.setTitle(shorten(message.title(), 200));
        notification.setBody(shorten(message.body(), 400));
        notification.setLink(message.link());
        notification.setHabitId(message.habitId());
        notification.setCreatedAt(now);
        boolean pushIt = !wanted.isQuiet(now) && subscriptions.existsByUserId(user.getId());
        notification.setPushState(pushIt ? PushState.PENDING : PushState.NONE);
        notifications.save(notification);
        if (message.type() == NotificationType.HABIT_REMINDER) {
            events.record(user.getId(), EventType.REMINDER_CREATED, message.habitId());
        }
        return true;
    }

    /** The signed-in user's latest notifications. Also remembers which time zone they're in now. */
    public SuccessResponse<NotificationListDTO> list(String username, ZoneId zone) {
        preferencesFor(username, zone);
        List<NotificationListDTO.Item> items = notifications.findTop30ByUserUsernameOrderByCreatedAtDesc(username).stream()
                .map(n -> new NotificationListDTO.Item(n.getId(), n.getType(), n.getTitle(), n.getBody(), n.getLink(),
                        n.getCreatedAt(), n.getReadAt() != null))
                .toList();
        return SuccessResponse.ok("Notifications found",
                new NotificationListDTO(notifications.countByUserUsernameAndReadAtIsNull(username), items));
    }

    public SuccessResponse<Void> markAllRead(String username) {
        notifications.markAllRead(username, Instant.now());
        return SuccessResponse.ok("Marked as read", null);
    }

    public SuccessResponse<NotificationPreferencesDTO> getPreferences(String username, ZoneId zone) {
        return SuccessResponse.ok("Preferences found", toDTO(preferencesFor(username, zone)));
    }

    public SuccessResponse<NotificationPreferencesDTO> savePreferences(String username, NotificationPreferencesDTO request, ZoneId zone) {
        if ((request.getQuietFrom() == null) != (request.getQuietTo() == null)) {
            throw ApiException.badRequest("Quiet hours need a start and an end");
        }
        NotificationPreference saved = preferencesFor(username, zone);
        logSwitches(saved, request);
        saved.setHabitReminders(request.isHabitReminders());
        saved.setMissedSessions(request.isMissedSessions());
        saved.setProgress(request.isProgress());
        saved.setWeeklyReview(request.isWeeklyReview());
        saved.setSquad(request.isSquad());
        saved.setReviewDay(request.getReviewDay());
        saved.setReviewTime(request.getReviewTime());
        saved.setQuietFrom(request.getQuietFrom());
        saved.setQuietTo(request.getQuietTo());
        return SuccessResponse.ok("Preferences saved", toDTO(saved));
    }

    public SuccessResponse<Void> subscribe(String username, PushSubscriptionRequest request) {
        if (!push.accepts(request)) throw ApiException.badRequest("That isn't a push address we can use");
        // Locked so the same browser signing up twice at once (two tabs) doesn't create two rows.
        UserEntity user = users.findByUsernameForUpdate(username);
        // The browser belongs to whoever is signed in on it now.
        PushSubscription subscription = subscriptions.findByEndpoint(request.endpoint()).orElseGet(PushSubscription::new);
        subscription.setUser(user);
        subscription.setEndpoint(request.endpoint());
        subscription.setP256dh(request.p256dh());
        subscription.setAuth(request.auth());
        subscriptions.save(subscription);
        return SuccessResponse.ok("This browser will get notifications", null);
    }

    public SuccessResponse<Void> unsubscribe(String username, String endpoint) {
        subscriptions.deleteByEndpointAndUserUsername(endpoint, username);
        return SuccessResponse.ok("This browser won't get notifications", null);
    }

    /** Removes news that is no longer true, so the person can also get it again once it is. */
    public void withdraw(UserEntity user, String key) {
        notifications.deleteAllByUserIdAndDedupeKey(user.getId(), key);
    }

    /** Removes "someone encouraged you" for a session that was taken back. */
    public void withdrawAbout(UserEntity user, UUID checkInId) {
        notifications.deleteAllByUserIdAndDedupeKeyStartingWithAndDedupeKeyEndingWith(user.getId(), "cheer:", ":" + checkInId);
    }

    /**
     * Removes squad news nobody has noticed yet. What was read or pushed stays: otherwise checking in and
     * undoing it over and over would message the whole squad each time.
     */
    public void withdrawUnseen(String key) {
        notifications.deleteAllByDedupeKeyAndReadAtIsNullAndPushStateIn(key, List.of(PushState.NONE, PushState.PENDING));
    }

    public void forgetHabit(UUID habitId) {
        notifications.deleteAllByHabitId(habitId);
    }

    private NotificationPreference preferencesFor(String username, ZoneId zone) {
        NotificationPreference found = preferences.findByUserUsername(username).orElse(null);
        if (found == null) {
            // Locked so two first requests at once don't both create the row.
            UserEntity user = users.findByUsernameForUpdate(username);
            found = preferences.findByUserUsername(username).orElseGet(() -> {
                NotificationPreference created = new NotificationPreference();
                created.setUser(user);
                created.setTimezone(zone.getId());
                return preferences.save(created);
            });
        }
        if (!found.getTimezone().equals(zone.getId())) found.setTimezone(zone.getId());
        return found;
    }

    private void logSwitches(NotificationPreference before, NotificationPreferencesDTO after) {
        boolean[][] pairs = {{before.isHabitReminders(), after.isHabitReminders()}, {before.isMissedSessions(), after.isMissedSessions()},
                {before.isProgress(), after.isProgress()}, {before.isWeeklyReview(), after.isWeeklyReview()}, {before.isSquad(), after.isSquad()}};
        UUID userId = before.getUser().getId();
        for (boolean[] pair : pairs) {
            if (pair[0] != pair[1]) events.record(userId, pair[1] ? EventType.NOTIFICATIONS_ENABLED : EventType.NOTIFICATIONS_DISABLED, null);
        }
    }

    private NotificationPreferencesDTO toDTO(NotificationPreference p) {
        NotificationPreferencesDTO dto = new NotificationPreferencesDTO();
        dto.setHabitReminders(p.isHabitReminders());
        dto.setMissedSessions(p.isMissedSessions());
        dto.setProgress(p.isProgress());
        dto.setWeeklyReview(p.isWeeklyReview());
        dto.setSquad(p.isSquad());
        dto.setReviewDay(p.getReviewDay());
        dto.setReviewTime(p.getReviewTime());
        dto.setQuietFrom(p.getQuietFrom());
        dto.setQuietTo(p.getQuietTo());
        dto.setTimezone(p.getTimezone());
        dto.setPushPublicKey(push.publicKey());
        return dto;
    }

    private static String shorten(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
